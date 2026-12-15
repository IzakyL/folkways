import { expect, test } from "@playwright/test";
import { tick } from "@izakyl/blockwright-minecraft";
import { cameraLookingAt } from "@izakyl/blockwright-minecraft/internal";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { box, changed, detail, picture, share } from "../shared/capture/pixels";
import { CONFIG_PATH, VisualRun, type CameraPose } from "../shared/capture/visual-kit";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { COMBAT_SHIP, ROOM_SIGNS, centreOf, type ShipRoom } from "../shared/combat/ship-rooms";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { mustCommand } from "../shared/ui/world-ui";

const PROFILE = `${CONFIG_PATH}#visual-ship-rooms`;
const ROOMS = Object.keys(ROOM_SIGNS);
// The missing-texture checker's magenta.
const missing = (r: number, g: number, b: number) => r > 200 && b > 200 && g < 60;

// Each room is cut away just under its ceiling, as a dollhouse is, and photographed from above on its own side of
// the keel. The cut stands on its floor (the room's lowest course) at the inside height its pattern gives its hull.
const INSIDE: Record<string, number> = { ship_bomb_bay: 3, ship_cargo_hold: 3, ship_medbay: 3, ship_droppod: 4,
  ship_gun_deck: 4, ship_magazine: 4, ship_winch: 4, ship_lookout: 6 };
const cutAt = (room: ShipRoom) => room.min.y + 1 + (INSIDE[room.pattern] ?? 3);

/** From above, on the room's own side of the keel, looking down at its floor. */
function poseFor(room: ShipRoom, keelX: number): CameraPose {
  const middle = centreOf(room);
  const target = { ...middle, y: room.min.y + 1 };
  const span = Math.max(room.max.x - room.min.x, room.max.z - room.min.z) + 1;
  const reach = span * 0.9 + 5;
  const side = Math.sign(middle.x - keelX) || 1;
  const position = { x: target.x + side * reach * 0.4, y: target.y + reach * 1.1, z: target.z + reach * 0.5 };
  return { dimension: "minecraft:overworld", position, ...cameraLookingAt(position, target), fov: 60 };
}

// The airship's combat rooms, each photographed from above as it stands joined into a ship: the gun deck, its
// magazine, the bomb bay, cargo hold, winch, lookout, medbay and the drop pod bay. Each room must hold the blocks that
// make it that room, fill its shot where the empty ground was, and draw no missing textures.
test("airship combat rooms on camera, each with the blocks that make it", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const id = newRunId();
  const run = new VisualRun("ship-rooms");
  run.note("profile", PROFILE);
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      config: PROFILE,
      server: { instance: `visual-ship-rooms-server-${id}`, trace: tracePath("visual", "ship-rooms-server") },
      client: { instance: `visual-ship-rooms-client-${id}`, trace: tracePath("visual", "ship-rooms-client") },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    const ground = Math.round(player.pos.y);
    for (const command of ["difficulty peaceful", "gamerule doMobSpawning false", "gamerule doDaylightCycle false",
      "time set noon", "weather clear", `gamemode spectator ${player.name}`]) {
      await mustCommand(server, command);
    }
    await client.run(QUIET_TOASTS);
    // The ship hangs over the flat ground east of the player, its magazine clear of the ground.
    const corner = { x: Math.round(player.pos.x) + 24, y: ground + 10, z: Math.round(player.pos.z) - 24 };
    const plan = await server.run(COMBAT_SHIP, { ...corner, colony: "", stamp: 0 });
    run.note("plan", plan.rooms.map(room => ({ pattern: room.pattern, min: room.min, max: room.max })));
    expect(plan.rooms.map(room => room.pattern)).toEqual(expect.arrayContaining(ROOMS));
    const lowest = Math.min(...plan.rooms.map(room => room.min.x));
    const highest = Math.max(...plan.rooms.map(room => room.max.x));
    const keel = (lowest + highest + 1) / 2;
    const near = Math.min(...plan.rooms.map(room => room.min.z));
    const far = Math.max(...plan.rooms.map(room => room.max.z));
    await mustCommand(server, `tp ${player.name} ${keel} ${ground + 30} ${far + 20}`);
    await tick.sprint(server, 20);
    await frames(client, 20);

    const rooms = plan.rooms.filter(room => ROOMS.includes(room.pattern));
    for (const room of rooms) {
      await run.shot(client, `${room.pattern}-ground`, { subject: `Where the ${room.pattern} will stand, before the ship`,
        worldState: { room: room.pattern, ship: false }, camera: poseFor(room, keel), hard: true });
    }

    const ship = await server.run(COMBAT_SHIP, { ...corner, colony: "", stamp: 1 });
    run.note("ship", { blocks: ship.blocks, rooms: ship.rooms.map(room => ({ pattern: room.pattern, blocks: room.blocks })) });
    await tick.sprint(server, 40);
    await frames(client, 30);
    // The whole ship from off its stern quarter, for the rooms side by side.
    const centre = { x: keel, y: corner.y + 4, z: (near + far + 1) / 2 };
    const reach = Math.max(highest - lowest, far - near) + 10;
    const position = { x: centre.x + reach * 0.7, y: centre.y + reach * 0.8, z: centre.z + reach * 0.7 };
    await run.shot(client, "ship", { subject: "The combat airship, every room joined, from off its stern quarter",
      worldState: { rooms: ship.rooms.map(room => room.pattern) }, hard: true,
      camera: { dimension: "minecraft:overworld", position, ...cameraLookingAt(position, centre), fov: 60 } });

    // The magazine hangs under the gun deck: it is cut last, after the gun deck's own shot.
    const shown = ship.rooms.filter(room => ROOMS.includes(room.pattern))
      .sort((a, b) => Number(a.pattern === "ship_magazine") - Number(b.pattern === "ship_magazine"));
    for (const room of shown) {
      const signs = ROOM_SIGNS[room.pattern];
      for (const sign of signs) {
        expect(Object.keys(room.blocks).some(block => sign.test(block)),
          `${room.pattern} holds ${sign}: ${JSON.stringify(room.blocks)}`).toBe(true);
      }
      await mustCommand(server, `fill ${room.min.x} ${cutAt(room)} ${room.min.z} ${room.max.x} ${room.max.y} `
        + `${room.max.z} minecraft:air`);
      await tick.sprint(server, 5);
      await run.shot(client, room.pattern, { subject: `Airship room: ${room.pattern}, cut away above its fittings`,
        worldState: { room: room.pattern, blocks: room.blocks }, camera: poseFor(room, keel), hard: true });
      const before = picture(run.rel(`${room.pattern}-ground.png`), 1);
      const after = picture(run.rel(`${room.pattern}.png`), 1);
      const middle = box(after.width * 0.4, after.height * 0.4, after.width * 0.2, after.height * 0.2);
      const whole = box(0, 0, after.width, after.height);
      run.note(`${room.pattern}.pixels`, { changed: changed(before, after, middle), detail: detail(after, middle),
        missing: share(after, whole, missing) });
      expect(changed(before, after, middle), `${room.pattern} fills the middle of its shot`).toBeGreaterThan(0.5);
      expect(detail(after, middle), `${room.pattern} is drawn with its blocks' detail, not a flat fill`)
        .toBeGreaterThan(8);
      expect(share(after, whole, missing), `${room.pattern} draws no missing textures`).toBeLessThan(0.001);
    }

    run.expectTaken([...ROOMS, "ship"]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

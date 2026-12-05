import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, screen, tick } from "@izakyl/blockwright-minecraft";
import { waitForElement } from "../ldlib2";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { VisualRun } from "../shared/capture/visual-kit";
import { tryCommand, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { BIND_COLONY, runColonyTask } from "../shared/colony/colony-tasks";
import { DISTRICT_CAMERA, DISTRICT_PROJECT, pressButton } from "../shared/colony/district-tool";
import { layFloor, tapV } from "../shared/combat/overhead";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { RESIZE } from "../shared/combat/rts-fixtures";
import { newRunId } from "../shared/harness/run-id";

const BOOK_ITEM = "folkways_core:colony_book";

type SeenRoom = { anchor: number[]; tier: number; uses: string[]; cells: number; door: boolean; title: string };

// The rooms the client was told about, as the Rooms lens draws them.
const ROOMS = defineTask<void, SeenRoom[]>({
  name: "folkways.visual.rooms.seen", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.engine.net.RoomsPacket"],
    body: `
var field = Class.forName("io.github.izakyl.folkways.core.world.client.ClientRooms").getDeclaredField("shown");
field.setAccessible(true);
var out = new ArrayList<Object>();
for (Object shown : (List<?>) field.get(null)) {
    var method = shown.getClass().getDeclaredMethod("room");
    method.setAccessible(true);
    var room = (RoomsPacket.Room) method.invoke(shown);
    var seen = new LinkedHashMap<String, Object>();
    seen.put("anchor", List.of(room.anchor().getX(), room.anchor().getY(), room.anchor().getZ()));
    seen.put("tier", room.tier());
    seen.put("uses", room.uses());
    seen.put("cells", room.cells().length);
    seen.put("door", room.door().isPresent());
    seen.put("title", room.title().getString());
    out.add(seen);
}
return out;
`,
  }),
});

test("view from above: the Rooms lens draws each room over its roof, tinted by grade, with its card", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("rooms");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      server: { trace: tracePath("visual", "rooms-server"), instance: `visual-rooms-server-${runId}` },
      client: { trace: tracePath("visual", "rooms-client"), instance: `visual-rooms-client-${runId}` },
    });
    const { server, client } = pair;
    await client.run(RESIZE, { width: 1920, height: 1080, scale: 2 });
    const grounded = await waitForGroundedPlayer(server);
    const at = { x: Math.round(grounded.pos.x), y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) };
    await tryCommand(server, "gamerule doMobSpawning false");
    await tryCommand(server, "gamerule doDaylightCycle false");
    await tryCommand(server, "time set noon");
    await layFloor(server, { x: at.x - 24, z: at.z - 24 }, { x: at.x + 24, z: at.z + 24 }, at.y,
      "minecraft:grass_block", 8);
    // A bedroom and a workshop under one roof, side by side and parted by a wall, north of the player; neither is
    // held by the colony, so only the lens asks for them.
    const o = { x: at.x - 5, y: at.y, z: at.z - 12 };
    const rel = (dx: number, dy: number, dz: number) => `${o.x + dx} ${o.y + dy} ${o.z + dz}`;
    for (const command of [
      `fill ${rel(0, 0, 0)} ${rel(10, 2, 5)} minecraft:spruce_planks`,
      `fill ${rel(1, 0, 1)} ${rel(4, 2, 4)} minecraft:air`,
      `fill ${rel(6, 0, 1)} ${rel(9, 2, 4)} minecraft:air`,
      `fill ${rel(-1, 3, -1)} ${rel(11, 3, 6)} minecraft:dark_oak_slab`,
      `setblock ${rel(2, 0, 5)} minecraft:oak_door[facing=south,half=lower]`,
      `setblock ${rel(2, 1, 5)} minecraft:oak_door[facing=south,half=upper]`,
      `setblock ${rel(7, 0, 5)} minecraft:oak_door[facing=south,half=lower]`,
      `setblock ${rel(7, 1, 5)} minecraft:oak_door[facing=south,half=upper]`,
      `setblock ${rel(3, 0, 2)} minecraft:red_bed[facing=north,part=foot]`,
      `setblock ${rel(3, 0, 1)} minecraft:red_bed[facing=north,part=head]`,
      `setblock ${rel(1, 0, 1)} minecraft:chest`,
      `setblock ${rel(4, 0, 1)} minecraft:torch`,
      `setblock ${rel(1, 0, 4)} minecraft:torch`,
      `setblock ${rel(4, 0, 4)} minecraft:torch`,
      `setblock ${rel(8, 0, 2)} minecraft:crafting_table`,
      `setblock ${rel(9, 0, 1)} minecraft:chest`,
      `setblock ${rel(6, 0, 1)} minecraft:torch`,
      `setblock ${rel(6, 0, 4)} minecraft:torch`,
      `setblock ${rel(9, 0, 4)} minecraft:torch`,
    ]) {
      await tryCommand(server, command);
    }
    await tryCommand(server, `tp ${grounded.name} ${at.x + 0.5} ${at.y} ${at.z + 0.5} 180 0`);
    await tryCommand(server, `item replace entity ${grounded.name} weapon.mainhand with ${BOOK_ITEM}`);
    await tick.sprint(server, 5);
    await runColonyTask(server, BIND_COLONY, { player: grounded.name });

    await tapV(client);
    await screen.waitFor(client, "OverheadScreen", { timeoutMs: 8_000 });
    const centre = { x: o.x + 5.5, y: o.y + 3, z: o.z + 3 };
    await client.run(DISTRICT_CAMERA, { at: centre, yaw: 0, pitch: 65, distance: 20 });
    await client.run(QUIET_TOASTS);
    await pressButton(client, "Rooms");
    // The lens asks every second; the server finds the anchors in view and surveys them one at a time.
    let rooms: SeenRoom[] = [];
    for (let attempt = 0; attempt < 20 && rooms.length < 2; attempt++) {
      await tick.sprint(server, 20);
      await frames(client, 25);
      rooms = await client.run(ROOMS, undefined);
    }
    const bedroom = rooms.find(room => room.uses.includes("sleep"));
    const workshop = rooms.find(room => room.uses.includes("folkways_vanilla:crafting"));
    expect(bedroom, `a bedroom among ${JSON.stringify(rooms)}`).toBeTruthy();
    expect(workshop, `a workshop among ${JSON.stringify(rooms)}`).toBeTruthy();
    expect(bedroom!.anchor).toEqual([o.x + 3, o.y, o.z + 2]);
    expect(bedroom!.cells, "the bedroom's 4 by 4 floor").toBe(16);
    expect(workshop!.cells, "the workshop's 4 by 4 floor").toBe(16);
    expect(bedroom!.door && workshop!.door, "each has its door").toBe(true);
    expect(bedroom!.tier, "a lit, furnished, roofed bedroom is a room").toBeGreaterThan(0);
    expect(bedroom!.title).toContain("Bedroom");

    const park = async () => {
      const seen = await client.run(DISTRICT_PROJECT, { points: [] });
      await input.move(client, { x: Math.round(seen.width / 2), y: 4 });
      await frames(client, 3);
    };
    await park();
    await run.shot(client, "01-day", {
      subject: "Rooms lens by day: a bedroom and a workshop drawn over their shared roof, tinted by grade, titled",
      worldState: { time: "noon" }, hard: true,
    });
    const [over] = (await client.run(DISTRICT_PROJECT, { points: [o.x + 3, o.y + 3, o.z + 3] })).at;
    await input.move(client, { x: Math.round(over.x), y: Math.round(over.y) });
    await frames(client, 5);
    await run.shot(client, "02-hover", {
      subject: "The bedroom under the pointer lit up, its title, scores and advice beside the pointer",
      worldState: { time: "noon" }, hard: true,
    });
    await input.click(client, { x: Math.round(over.x), y: Math.round(over.y) });
    await tick.sprint(server, 5);
    await frames(client, 10);
    expect(await waitForElement(client, { id: "folkways.room.card" }), "a click opens the room's card").toBeTruthy();
    await run.shot(client, "03-card", {
      subject: "The bedroom's card docked: completeness, spaciousness and comfort, its grade and what would raise it",
      worldState: { time: "noon" }, hard: true,
    });
    await tryCommand(server, "time set midnight");
    await tick.sprint(server, 2);
    await park();
    await frames(client, 10);
    await run.shot(client, "04-night", {
      subject: "Rooms lens at night: the fills and lines still read on a dark roof",
      worldState: { time: "midnight" }, hard: true,
    });
    await client.run(DISTRICT_CAMERA, { at: centre, yaw: 30, pitch: 40, distance: 26 });
    await frames(client, 10);
    await run.shot(client, "05-night-oblique", {
      subject: "Rooms lens at night from a low angle: the plan stays on the roof over each room",
      worldState: { time: "midnight" }, hard: true,
    });
  } finally {
    run.write();
    await pair?.teardown(testInfo);
  }
});

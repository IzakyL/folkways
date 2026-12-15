import { expect, test } from "@playwright/test";
import { cameraPath } from "@izakyl/blockwright-cinema";
import { camera, defineTask, input, javaTask, screen, tick, world } from "@izakyl/blockwright-minecraft";
import { clickElement } from "../ldlib2";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { runColonyTask } from "../shared/colony/colony-tasks";
import { driveShip, shipPose } from "../shared/colony/sable-probe";
import { openRtsTool, tapV } from "../shared/combat/overhead";
import { frames, safeAction, tryCommand } from "../shared/harness/bw-helpers";
import { foundPromoColonyFast } from "./fast-setup";
import { cinematicWorld, launchPromoPair, promoClip, sleepMs, take, type PromoPair } from "./promo-kit";
import { LABELS, LOOK_AT, ZOOM_BAR, ZOOM_BAR_ONLY, ZOOM_GLIDE, openOverheadMapped } from "./overhead-diorama";
import { FOLLOW_POD } from "./sky-follow";
import { stageCamp } from "./sky-camp";
import { inspectHelm, stageHelm } from "./sky-helm";
import { dropPods, stagePods } from "./sky-pods";
import { FLIGHT, SORTIE_SCENE as SCENE, stageDeckHands } from "./sky-ship";

const ORIGIN = { x: -40, y: 128, z: 40 };

// Set the camera marker between shots, leaving the actual Control screen and its input handlers in charge.
const FRAME = defineTask<{ x: number; y: number; z: number; pitch: number }, boolean>({
  name: "folkways.promo.sortie-frame", side: "client",
  source: javaTask({ body: `
var mc = net.minecraft.client.Minecraft.getInstance();
var eye = mc.getCameraEntity();
if (eye == mc.player) throw new IllegalStateException("No overhead camera");
var args = Args.of(ctx);
eye.moveTo(args.number("x"), args.number("y"), args.number("z"), 180, (float) args.number("pitch"));
eye.setOldPosAndRot();
return true;` }),
});

// Locate each reading in the current frame. Sable can settle a few degrees either way, and
// the resident inside a bay is separately selectable just below its label.
const READINGS = defineTask<{ ids: string[] }, Record<string, { x: number; y: number }>>({
  name: "folkways.promo.readings", side: "client",
  source: javaTask({ body: `
var ids = Args.of(ctx).list("ids");
var window = net.minecraft.client.Minecraft.getInstance().getWindow();
var points = new HashMap<String, Map<String, Integer>>();
for (int y = 4; y < window.getGuiScaledHeight(); y += 6) {
    for (int x = 4; x < window.getGuiScaledWidth(); x += 8) {
        var id = io.github.izakyl.folkways.core.front.client.ColonyHighlightState.controlCardAt(x, y);
        if (id.isEmpty() || !ids.contains(id.get().toString())) continue;
        points.putIfAbsent(id.get().toString(), Map.of("x", x + 4, "y", y + 6));
    }
}
return points;` }),
});

const STEER = defineTask<{ structure: string; enabled: boolean }, boolean>({
  name: "folkways.promo.sortie-steer", side: "server",
  source: javaTask({ body: `
var args = Args.of(ctx);
var ships = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(ctx.server().overworld());
var ship = (dev.ryanhcode.sable.sublevel.ServerSubLevel) ships.getSubLevel(UUID.fromString(args.string("structure")));
ship.getUserDataTag().putBoolean("helmFlight", Boolean.TRUE.equals(args.value("enabled")));
return true;` }),
});

test("a resident pilots the airship above a bandit camp and the five bays deploy", async ({}, info) => {
  const run = take("sortie");
  let pair: PromoPair | undefined;
  try {
    pair = await launchPromoPair("sortie", { config: "blockwright.toml#promo-sortie" });
    const { server, client } = pair;
    const player = (await waitForGroundedPlayer(server)).name;
    const command = (line: string) => world.command(server, line);
    const advance = (ticks: number) => tick.sprint(server, ticks);
    const click = (x: number, y: number, button: "left" | "right" = "left") =>
      input.click(client, { x, y }, { button });
    const fly = async (name: string, seconds: number, fov: number, keys: number[][], effect?: () => Promise<void>) => {
      const path = cameraPath(keys.map(([at, x, y, z, a, b, c]) => ({
        at, position: { x, y, z }, target: { x: a, y: b, z: c },
      })));
      const poses = Array.from({ length: seconds * 10 + 1 }, (_, i) => path.at(i / 10));
      await camera.set(client, { ...poses[0], fov });
      await sleepMs(1100);
      await promoClip(run, client, server, name, {
        subject: name, seconds: seconds + .35,
        during: async () => {
          await camera.fly(client, { poses, durationMs: seconds * 1000, fov });
          await Promise.all([sleepMs(seconds * 1000), effect?.()]);
        },
      });
      await camera.reset(client);
    };

    await tryCommand(server, "op " + player);
    await cinematicWorld(server);
    await command("difficulty normal");
    await command("gamerule showDeathMessages false");
    await command("time set 9000");
    await command("gamemode creative " + player);
    await command("forceload add -96 -48 80 80");
    await command(`tp ${player} -40 140 0`);
    await advance(10);
    await safeAction(() => screen.dismiss(client));
    await camera.fov(client, 58);
    const scene = await runColonyTask(server, SCENE, { origin: ORIGIN });
    await command(`tp ${player} -40 129 41`);
    await command(`item replace entity ${player} weapon.mainhand with folkways_core:colony_book`);
    const { colony_id } = await foundPromoColonyFast(server, player, scene.members);
    await stageDeckHands(server, player, colony_id, ORIGIN);
    await command("gamemode spectator " + player);
    await command("sable assemble area -65 118 30 -4 137 50");
    const { structure } = await runColonyTask(server, FLIGHT, { colony_id, speed: 0 });
    run.note("camp", await stageCamp(server, 12, 71, 53));
    const { bays } = await stagePods(server, colony_id, ORIGIN, structure);
    run.note("bays", bays);
    await advance(15);
    run.note("drives", await stageHelm(server, colony_id, ORIGIN, structure));

    // Opening: Diorama's map of the region, then down the zoom bar through the tabletop into the round, past the camp
    // to rest on the airship's deck. Only the zoom bar stays on screen.
    await command("gamemode creative " + player);
    await command(`tp ${player} -12 140 46 180 0`);
    await camera.hud(client, false);
    await openOverheadMapped(server, client, 20);
    // The lens change lays the screen out afresh, so the chips are put away after it.
    await client.run(LABELS, { shown: false });
    await frames(client, 5);
    await client.run(ZOOM_BAR_ONLY);
    // The map opens over the ship and the camp together, then the view drifts onto the deck as it comes down.
    await client.run(LOOK_AT, { x: -12, y: 100, z: 46 });
    const stops = await client.run(ZOOM_BAR, {});
    const far = stops.map + (1 - stops.map) * .26;
    const near = stops.flat * .985;
    const ship = await shipPose(server, structure);
    run.note("zoom", { stops, far, near, ship });
    await client.run(ZOOM_BAR, { to: far });
    // In the corner, clear of the edge that pans the view and of anything with a hover card.
    await input.move(client, { x: 2, y: 2 });
    await sleepMs(1500);
    await promoClip(run, client, server, "overview", {
      subject: "Diorama's map zooms down the bar into the view from above", seconds: 10,
      during: async () => {
        await sleepMs(1000);
        await client.run(ZOOM_GLIDE, { from: far, to: near, seconds: 7,
          toward: { x: Math.round(ship.x), y: 129, z: Math.round(ship.z) } });
      },
    });
    run.note("overview", await client.run(ZOOM_BAR, {}));
    await client.run(LABELS, { shown: true });
    await tapV(client);
    await command("gamemode spectator " + player);
    await command(`tp ${player} -40 129 41`);
    await camera.hud(client, false);
    await fly("deck", 5, 68, [
      [0, -29, 132, 47, -44, 130, 40], [2.5, -34, 131.8, 47, -46, 130, 40],
      [5, -40, 131.5, 47, -49, 130, 40],
    ]);
    await camera.hud(client, true);
    await command("gamemode creative " + player);
    await command(`tp ${player} -39 129 51 180 0`);
    await advance(8);
    await openRtsTool(client);
    await client.run(FRAME, { x: -16, y: 179, z: 92, pitch: 56 });
    await tick.freeze(server, false);
    const helm = () => inspectHelm(server, colony_id, structure);
    await expect.poll(async () => (await helm()).staffed, { timeout: 20000 }).toBe(1);
    await tick.freeze(server, true);
    await promoClip(run, client, server, "order", {
      subject: "Select the bow and right-click the north yard", seconds: 16,
      during: async () => {
        await sleepMs(800);
        await click(425, 159);
        await sleepMs(1300);
        await click(594, 340, "right");
        await expect.poll(async () => (await helm()).operating).toBe(true);
        run.note("order", await helm());
        await server.run(STEER, { structure, enabled: true });
      },
    });
    expect((await shipPose(server, structure)).x).toBeGreaterThan(ORIGIN.x + 10);
    await tapV(client);
    await command("gamemode spectator " + player);
    await camera.hud(client, false);
    await command(`tp ${player} 51 147 76`);
    await fly("arrival", 6, 54, [
      [0, 54, 151, 73, 7, 126, 41], [3, 48, 149, 85, 13, 126, 42], [6, 31, 144, 94, 13, 125, 41],
    ]);

    // Reset the mark between takes. Hold the deck still for repeatable angles on the five adjacent controls.
    await server.run(STEER, { structure, enabled: false });
    const start = await shipPose(server, structure);
    await driveShip(server, structure, { x: 10.5 - start.x, y: 0, z: 40.9 - start.z }, advance, 240);
    await camera.hud(client, true);
    await command("gamemode creative " + player);
    await command(`tp ${player} 11 128 48 180 0`);
    await advance(6);
    await openRtsTool(client);
    await advance(6);
    await client.run(FRAME, { x: 12, y: 142, z: 66, pitch: 48 });
    await sleepMs(650);
    const readings = await client.run(READINGS, { ids: bays.map(bay => bay.facility) });
    run.note("readings", readings);
    expect(Object.keys(readings)).toHaveLength(5);
    const selectBay = (number: number) => {
      const point = readings[bays.find(bay => bay.number === number)!.facility];
      return click(point.x, point.y);
    };
    await promoClip(run, client, server, "control", {
      subject: "Switch from the first crew bay to the emplacement bay", seconds: 7,
      during: async () => {
        await sleepMs(850);
        await selectBay(1);
        await sleepMs(1050);
        await clickElement(client, { id: "folkways.card.button.drop_1" });
        await sleepMs(1750);
        await selectBay(5);
        await sleepMs(1150);
        await clickElement(client, { id: "folkways.card.button.drop_5" });
      },
    });
    await tapV(client);
    await command("gamemode spectator " + player);
    await camera.hud(client, false);
    await command(`item replace entity ${player} weapon.mainhand with air`);
    await command(`tp ${player} 17 119 63`);
    // Two staged inserts, with no change to the ship, camp or simulation.
    const burst = async (at: string) => {
      await sleepMs(1150);
      await command(`particle minecraft:poof ${at} 0 0 0 0 1 force`);
      await command(`particle minecraft:explosion_emitter ${at} 0 0 0 0 1 force`);
      await command(`playsound minecraft:entity.generic.explode master @a ${at} 3 0.8 0.8`);
      await command(`particle minecraft:campfire_cosy_smoke ${at} 1 1 1 0.04 50 force`);
    };
    await fly("bow", 3, 55, [
      [0, 42, 137, 55, 31, 133, 45], [3, 42, 135, 51, 31, 133, 46],
    ], () => burst("32 133 50"));
    await fly("wall", 3, 62, [
      [0, 26, 85, 79, 12, 74, 53], [3, 22, 83, 75, 12, 74, 53],
    ], () => burst("12 74 59"));
    const follow = async (name: string, numbers: number[], tracked: number, seconds: number) => {
      const bay = bays.find(bay => bay.number === tracked)!;
      await client.run(FOLLOW_POD, { pod: bay.pod, close: name === "impact" });
      await sleepMs(650);
      try {
        await promoClip(run, client, server, name, {
          subject: "Uninterrupted descent at normal game speed", seconds,
          during: async () => {
            await sleepMs(720);
            const result = await dropPods(server, structure, numbers);
            expect(result.released).toContain(tracked);
            run.note(name, result);
          },
        });
      } finally {
        await camera.reset(client);
      }
    };
    // Compile the cutaway task before the shutter opens. The other two gates already have orders.
    await dropPods(server, structure, []);
    await follow("salvo", [1, 2, 3], 2, 3.4);
    await command(`tp ${player} 17 77 58`);
    for (const x of [11, 15, 18]) await command(`summon minecraft:vindicator ${x} 72 55 {PersistenceRequired:1b}`);
    await follow("impact", [4, 5], 4, 5.8);
    await fly("courtyard", 4, 63, [
      [0, 18, 75, 58, 15, 73, 51], [2, 13, 76, 59, 14, 73, 51], [4, 8, 78, 60, 14, 73, 51],
    ]);
    await advance(140);
    await fly("reveal", 6, 64, [
      [0, 14, 80, 58, 14, 73, 51], [2, 12, 89, 67, 13, 74, 52],
      [4, 3, 98, 79, 12, 74, 53], [6, -12, 107, 86, 12, 74, 53],
    ]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(info);
  }
});

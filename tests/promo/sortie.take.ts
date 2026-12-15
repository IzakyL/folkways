import { expect, test } from "@playwright/test";
import { cameraPath } from "@izakyl/blockwright-cinema";
import { camera, input, screen, tick, world } from "@izakyl/blockwright-minecraft";
import { fileURLToPath } from "node:url";
import { clickElement, panelElements } from "../ldlib2";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { runColonyTask } from "../shared/colony/colony-tasks";
import { shipPose } from "../shared/colony/sable-probe";
import { openRtsTool, tapV } from "../shared/combat/overhead";
import { PROJECT_POINT } from "../shared/combat/rts-fixtures";
import { frames, safeAction, tryCommand } from "../shared/harness/bw-helpers";
import { foundPromoColonyFast } from "./fast-setup";
import { LABELS, LOOK_AT, ZOOM_BAR, ZOOM_BAR_ONLY, ZOOM_GLIDE, openOverheadMapped } from "./overhead-diorama";
import { cinematicWorld, launchPromoPair, promoClip, sleepMs, take, type PromoPair } from "./promo-kit";
import { campStatus, growCamp, postGuards, stageCamp, type Camp } from "./sky-camp";
import { inspectHelm, stageHelm } from "./sky-helm";
import { seatSquad, stageRooms, stations, stockRooms } from "./sky-rooms";
import { FLIGHT, stageDeckHands } from "./sky-ship";
import { BOUNDS, SORTIE_SCENE as SCENE } from "./sky-zeppelin";
import { BLOCKS, COMMAND, FRAME, GROUND, LAND, PICK, PODS, READ, SIGNAL, SQUAD_ORDER, SQUAD_STATE, STEER } from "./sky-sortie";

const ORIGIN = { x: -40, y: 128, z: 40 };
// Open plains south of the lake, a short flight from the settlement.
const CAMP = { x: 0, z: 96 };
// Low enough for the winch and the pods, high enough for the gun to reach down at the camp. This is the hull's centre of
// mass, which the envelope lifts well above the gondola floor.
const CRUISE = 119;
// Where each station stands relative to the hull's pose, measured on the level hull.
const GUN = { x: 17.6, z: 1.9 };
const RACK = { x: -0.4, z: -4.1 };
const TUBES = [-7.4, -3.4, 0.6, 4.6];
const TUBE_Z = 5.9;
const WINCH = { x: -7.4, z: -4.1 };
// The middle of the keel corridor's floor in the gondola, relative to the hull's pose.
const DECK = { x: 0.1, y: -9.8, z: 0.9 };

type Vec = { x: number; y: number; z: number };

test("the airship raids a growing bandit camp near the settlement with its rooms and its squad", async ({}, info) => {
  test.setTimeout(Math.max(info.timeout, 90 * 60_000));
  const run = take("sortie");
  let pair: PromoPair | undefined;
  try {
    pair = await launchPromoPair("sortie", {
      config: "blockwright.toml#promo-sortie",
      files: { server: { "config/folkways_hostile_camps-server.toml": fileURLToPath(new URL("sortie-hostile-camps.toml", import.meta.url)) } },
    });
    const { server, client } = pair;
    const player = (await waitForGroundedPlayer(server)).name;
    const command = (line: string) => world.command(server, line);
    const advance = (ticks: number) => tick.sprint(server, ticks);
    const click = (at: { x: number; y: number }, button: "left" | "right" = "left") =>
      input.click(client, { x: at.x, y: at.y }, { button });
    const project = (at: Vec) => client.run(PROJECT_POINT, { at });
    const fly = async (name: string, seconds: number, fov: number, keys: number[][], effect?: () => Promise<unknown>) => {
      const path = cameraPath(keys.map(([at, x, y, z, a, b, c]) => ({
        at, position: { x, y, z }, target: { x: a, y: b, z: c },
      })));
      const poses = Array.from({ length: Math.round(seconds * 10) + 1 }, (_, i) => path.at(i / 10));
      // Resetting the camera after a shot brings the HUD back.
      await camera.hud(client, false);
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
    // A still camera on a point, for shots where the action carries the frame.
    const hold = (name: string, seconds: number, fov: number, from: Vec, to: Vec, effect?: () => Promise<unknown>) =>
      fly(name, seconds, fov, [[0, from.x, from.y, from.z, to.x, to.y, to.z],
        [seconds, from.x, from.y, from.z, to.x, to.y, to.z]], effect);

    await tryCommand(server, "op " + player);
    await cinematicWorld(server);
    await command("difficulty normal");
    await command("gamerule showDeathMessages false");
    // Camps only grow and reinforce while mobs may spawn.
    await command("gamerule doMobSpawning true");
    await command("time set 6000");
    await command("gamemode creative " + player);
    await command("forceload add -96 -48 96 144");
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
    const corner = (at: number[]) => at.map((v, i) => v + [ORIGIN.x, ORIGIN.y, ORIGIN.z][i]).join(" ");
    // The envelope makes this a large assembly, which outlasts a command's default timeout.
    await world.command(server, `sable assemble area ${corner(BOUNDS.min)} ${corner(BOUNDS.max)}`, { timeoutMs: 120_000 });
    const { structure } = await runColonyTask(server, FLIGHT, { colony_id, speed: 0 });
    const camp = await stageCamp(server, colony_id, CAMP.x, CAMP.z);
    run.note("camp", camp);
    await advance(15);
    run.note("drives", await stageHelm(server, colony_id, ORIGIN, structure));
    run.note("rooms", await stageRooms(server, colony_id, ORIGIN, structure));
    run.note("stock", await stockRooms(server, colony_id, structure, { shot: "createbigcannons:he_shell", count: 3 }));
    await advance(60);
    const squad = await seatSquad(server, colony_id, structure, player, 3) as { squad: string; riders: string[] };
    run.note("squad", squad);
    const rooms = await stations(server, colony_id, structure);
    run.note("stations", rooms);

    const steer = (to: { x?: number; z?: number; helm?: boolean; height?: number }) =>
      server.run(STEER, { structure, ...to });
    const pose = () => steer({});
    const signal = (label: string, index: number, part: string, value?: number[]) =>
      server.run(SIGNAL, { colony: colony_id, structure, label, index, part, value });
    const read = (label: string, index: number, part: string) =>
      server.run(READ, { colony: colony_id, structure, label, index, part });
    const members = () => server.run(SQUAD_STATE, { colony: colony_id });
    const order = (op: "stop" | "loot" | "move" | "attack", points?: number[][]) =>
      server.run(SQUAD_ORDER, { colony: colony_id, op, points });
    const status = () => campStatus(server, camp.camp) as Promise<Camp>;
    // Ground (or canopy) height under a camera and its subject, so low cameras stay clear of hills and trees.
    const ground = (...at: number[][]) => server.run(GROUND, { at });
    // Eases the hull to a station between shots, then lets it settle.
    const moveTo = async (x: number, z: number) => {
      await steer({ x, z, helm: false, height: CRUISE });
      for (let i = 0; i < 80; i++) {
        await advance(20);
        const at = await pose();
        if (Math.hypot(at.x - x, at.z - z) < .25 && Math.abs(at.y - CRUISE) < .5) break;
      }
      await advance(40);
      return pose();
    };
    const shots: [string, () => Promise<unknown>][] = [];
    const shot = (name: string, body: () => Promise<unknown>) => shots.push([name, body]);

    // Opening: Diorama's map of the region, then down the zoom bar through the tabletop into the round, to rest on
    // the airship's deck. Only the zoom bar stays on screen.
    shot("overview", async () => {
      await command("gamemode creative " + player);
      await command(`tp ${player} -12 140 46 180 0`);
      await camera.hud(client, false);
      await openOverheadMapped(server, client, 20);
      await client.run(LABELS, { shown: false });
      await frames(client, 5);
      await client.run(ZOOM_BAR_ONLY);
      await client.run(LOOK_AT, { x: -16, y: 100, z: 62 });
      const stops = await client.run(ZOOM_BAR, {});
      const far = stops.map + (1 - stops.map) * .26;
      const near = stops.flat * .985;
      const ship = await shipPose(server, structure);
      await client.run(ZOOM_BAR, { to: far });
      await input.move(client, { x: 2, y: 2 });
      await sleepMs(1500);
      await promoClip(run, client, server, "overview", {
        subject: "Diorama's map zooms down the bar onto the airship", seconds: 10,
        during: async () => {
          await sleepMs(1000);
          await client.run(ZOOM_GLIDE, { from: far, to: near, seconds: 7,
            toward: { x: Math.round(ship.x), y: 129, z: Math.round(ship.z) } });
        },
      });
      await client.run(LABELS, { shown: true });
      await tapV(client);
    });

    // The camp: a spawner hut on the plains a short way from the settlement, adding a yard, a watchtower and a keep.
    shot("camp", async () => {
      await command("gamemode spectator " + player);
      await command(`tp ${player} ${CAMP.x - 6} 90 ${CAMP.z + 34}`);
      await camera.hud(client, false);
      let grown = camp;
      // From the south-west, clear of where the watchtower will rise.
      await fly("camp", 7, 60, [
        [0, CAMP.x - 34, 100, CAMP.z + 42, CAMP.x - 4, 72, CAMP.z + 6],
        [7, CAMP.x - 20, 103, CAMP.z + 48, CAMP.x - 1, 72, CAMP.z + 7],
      ], async () => {
        await sleepMs(2200);
        grown = await growCamp(server, camp.camp);
        await sleepMs(2200);
        grown = await growCamp(server, camp.camp);
      });
      run.note("grown", grown);
      // Its guards stand their posts by the yard and the keep; zombies come from the spawners once alerted.
      const sites = grown.chests.slice(1).map(([x, y, z]) => [x + 2, y, z + 2]);
      run.note("guards", await postGuards(server, sites.slice(0, 2)));
      Object.assign(camp, grown);
    });

    // The helm order: select the hull from above, then right-click where it should fly.
    const keep = () => camp.spawners.reduce((a, b) => (b[0] > a[0] ? b : a));
    const hut = () => camp.spawners.reduce((a, b) => (b[0] < a[0] ? b : a));
    const helmOrder = async (name: string, target: { x: number; z: number }, frame: Vec & { yaw: number; pitch: number }) => {
      const at = await pose();
      await command("gamemode creative " + player);
      await command(`tp ${player} ${at.x - 3} ${at.y + 2} ${at.z + 20}`);
      await advance(10);
      await camera.hud(client, true);
      await openRtsTool(client);
      await client.run(FRAME, frame);
      await tick.freeze(server, false);
      const helm = () => inspectHelm(server, colony_id, structure);
      await expect.poll(async () => (await helm()).staffed, { timeout: 20000 }).toBe(1);
      await tick.freeze(server, true);
      await steer({ helm: true, height: CRUISE });
      await promoClip(run, client, server, name, {
        subject: "Select the hull and right-click where it should fly", seconds: 7,
        during: async () => {
          await sleepMs(900);
          await click(await project({ x: at.x + 2, y: at.y + 3, z: at.z }));
          await sleepMs(1500);
          const ground = await project({ x: target.x, y: 72, z: target.z });
          await click(ground, "right");
          await expect.poll(async () => (await helm()).operating, { timeout: 4000 }).toBe(true);
          await sleepMs(1800);
        },
      });
      run.note(name, await helm());
      await tapV(client);
      await command("gamemode spectator " + player);
    };
    // The grown camp's footprint: its modules land at random around the core, so later shots frame what is there.
    const footprint = () => {
      const boxes = camp.modules.map(text => Object.fromEntries(
        [...text.matchAll(/(min|max)([XYZ])=(-?\d+)/g)].map(([, end, axis, value]) => [end + axis, Number(value)])));
      const min = (key: string) => Math.min(...boxes.map(b => b[key]));
      const max = (key: string) => Math.max(...boxes.map(b => b[key]));
      const box = {
        minX: min("minX"), minY: min("minY"), minZ: min("minZ"),
        maxX: max("maxX"), maxY: max("maxY"), maxZ: max("maxZ"),
      };
      return { ...box, x: (box.minX + box.maxX) / 2, z: (box.minZ + box.maxZ) / 2 };
    };
    const strike = () => ({ x: keep()[0] - 60 - GUN.x, z: keep()[2] - GUN.z });
    shot("order", () => helmOrder("order", strike(), { x: -40, y: 172, z: 84, yaw: 180, pitch: 58 }));

    // Under way: the hull comes about over the lake and drops to its cruising height.
    shot("arrival", async () => {
      await camera.hud(client, false);
      const from = await pose();
      const to = strike();
      const mid = { x: (from.x + to.x) / 2, z: (from.z + to.z) / 2 };
      await command(`tp ${player} ${mid.x} 120 ${mid.z}`);
      await fly("arrival", 7, 56, [
        [0, from.x + 26, 128, from.z + 30, from.x, 124, from.z + 8],
        [7, mid.x + 30, 118, mid.z + 26, mid.x - 4, 112, mid.z],
      ]);
      run.note("arrived", await moveTo(to.x, to.z));
    });

    // The gun deck from above: pick the keep on the ground through the card, then fire a real shell.
    shot("aim", async () => {
      const at = await pose();
      const target = keep();
      await command("gamemode creative " + player);
      await command(`tp ${player} ${at.x - 2} ${at.y + 2} ${at.z + 20}`);
      await advance(10);
      await camera.hud(client, true);
      await openRtsTool(client);
      // South of the line from the gun to the keep, so the ship and the camp share the frame.
      await client.run(FRAME, { x: target[0] - 30, y: at.y + 40, z: target[2] + 52, yaw: 180, pitch: 44 });
      await advance(40);
      const gun = rooms.gun_deck[0];
      await promoClip(run, client, server, "aim", {
        subject: "Select the gun deck, pick the keep through the card", seconds: 8,
        during: async () => {
          await sleepMs(800);
          await click(await project({ x: gun.world[0], y: gun.world[1], z: gun.world[2] }));
          await sleepMs(500);
          const card = (await panelElements(client)).some(el => el.id === "folkways.card.target.aim");
          if (!card) run.note("aim-select", { commanded: await client.run(COMMAND, { facility: gun.facility }) });
          await sleepMs(900);
          await clickElement(client, { id: "folkways.card.target.aim" });
          await sleepMs(700);
          await click(await project({ x: target[0], y: target[1], z: target[2] }));
          await sleepMs(3500);
        },
      });
      run.note("aim", await read("gun_deck", 0, "fire"));
      for (let i = 0; i < 30 && (await read("gun_deck", 0, "fire")).busy !== "Bool[on=false]"; i++) await advance(20);
      await promoClip(run, client, server, "fire", {
        subject: "Fire from the card", seconds: 5,
        during: async () => {
          await sleepMs(900);
          await clickElement(client, { id: "folkways.card.button.fire" });
          await sleepMs(3500);
        },
      });
      await tapV(client);
      await command("gamemode spectator " + player);
      await camera.hud(client, false);
    });

    shot("impact", async () => {
      const target = keep();
      await advance(60);
      const cam = { x: target[0] + 10, z: target[2] + 28 };
      const floor = await ground([cam.x, cam.z], [target[0] + 5, target[2] + 14]);
      await command(`tp ${player} ${cam.x} ${floor + 12} ${cam.z}`);
      await hold("impact", 4.5, 62, { x: cam.x, y: floor + 11, z: cam.z },
        { x: target[0] - 3, y: target[1] + 4, z: target[2] }, async () => {
          await sleepMs(500);
          run.note("impact-fire", await signal("gun_deck", 0, "fire"));
        });
    });

    // The bomb bay over the spawner hut: the racks let go of real primed TNT.
    shot("bomb", async () => {
      const target = hut();
      await moveTo(target[0] - RACK.x, target[2] - RACK.z);
      await command(`tp ${player} ${target[0] + 2} 80 ${target[2] + 24}`);
      await hold("bomb", 6, 66, { x: target[0] + 2, y: 78, z: target[2] + 24 },
        { x: target[0] - 1, y: 87, z: target[2] }, async () => {
          await sleepMs(700);
          run.note("bomb-0", await signal("bomb_bay", 0, "release"));
          await sleepMs(1300);
          run.note("bomb-1", await signal("bomb_bay", 1, "release"));
        });
      // The rest of the racks on the keep, off camera, until both spawners are gone.
      for (let i = 0; i < 6; i++) {
        const left = await server.run(BLOCKS, { at: camp.spawners });
        run.note("spawners", left);
        if (left.every(id => id !== "minecraft:spawner")) break;
        const standing = camp.spawners.find((_, n) => left[n] === "minecraft:spawner")!;
        await moveTo(standing[0] - RACK.x - (i % 2) * 2, standing[2] - RACK.z);
        await signal("bomb_bay", i % 2, "release");
        await advance(100);
        if (i === 3) await stockRooms(server, colony_id, structure, { shot: "createbigcannons:he_shell", count: 3 });
      }
      run.note("camp-after-bombs", await status());
    });

    // The squad card: its members ride the crew pods, so it offers Launch, and only their gates fire.
    let tracked: string | null = null;
    shot("launch", async () => {
      const area = footprint();
      const land = { x: Math.round(area.x), z: area.maxZ + 6 };
      const at = await moveTo(land.x - TUBES[1], land.z - TUBE_Z);
      const pods = await server.run(PODS, { colony: colony_id, structure });
      run.note("pods", pods);
      tracked = pods[1];
      // Launch is offered only to a commander standing aboard: on the deck, not hovering over it.
      await command("gamemode creative " + player);
      await command(`tp ${player} ${at.x + DECK.x - 3} ${at.y + DECK.y + 1.1} ${at.z + DECK.z}`);
      await server.run(LAND, { player });
      await tick.freeze(server, false);
      await sleepMs(2000);
      await tick.freeze(server, true);
      await camera.hud(client, true);
      await openRtsTool(client);
      await client.run(FRAME, { x: at.x + 4, y: at.y + 30, z: at.z + 40, yaw: 175, pitch: 38 });
      await advance(40);
      // Picking the squad's members brings up its card. The selection pulls the view in, so stand back after.
      // The client learns the riders once the player has stood aboard a moment, so pick until the card offers Launch.
      let offered = false;
      for (let i = 0; i < 30 && !offered; i++) {
        await client.run(PICK, { residents: squad.riders });
        await advance(10);
        await sleepMs(300);
        offered = (await panelElements(client)).some(el => el.id === "folkways.rts.unit.launch");
      }
      run.note("launch-offered", offered);
      await client.run(FRAME, { x: at.x + 4, y: at.y + 30, z: at.z + 40, yaw: 175, pitch: 38 });
      await advance(5);
      await promoClip(run, client, server, "launch", {
        subject: "The squad card offers Launch", seconds: 4.2,
        during: async () => {
          await sleepMs(1600);
          await clickElement(client, { id: "folkways.rts.unit.launch" });
          await sleepMs(1300);
        },
      });
      await tapV(client);
      await command("gamemode spectator " + player);
      await camera.hud(client, false);
    });

    // The pods come down on the far side of the camp; a camera on the ground watches them land.
    shot("descent", async () => {
      if (!tracked) throw new Error("No pod docked in the squad's tube");
      const area = footprint();
      const land = { x: area.x, z: area.maxZ + 6 };
      const floor = await ground([land.x - 14, land.z + 14], [land.x - 7, land.z + 7], [land.x, land.z]);
      const from = { x: land.x - 14, y: floor + 3, z: land.z + 14 };
      await command(`tp ${player} ${from.x} ${from.y} ${from.z}`);
      await hold("descent", 4.2, 66, from, { x: land.x, y: floor + 9, z: land.z });
    });

    // Out of the pods as the same squad, and straight on at the camp under its order.
    shot("assault", async () => {
      await advance(30);
      run.note("landed", await members());
      const area = footprint();
      run.note("attack", await order("attack", [[Math.round(area.x), Math.round(area.z)]]));
      const floor = await ground([area.x - 10, area.maxZ + 18], [area.x + 2, area.maxZ + 14], [area.x, area.maxZ + 6]);
      const from = { x: area.x - 10, y: floor + 6, z: area.maxZ + 18 };
      await command(`tp ${player} ${from.x} ${from.y} ${from.z}`);
      await fly("assault", 7, 64, [
        [0, from.x, from.y, from.z, area.x, floor - 2, area.maxZ],
        [7, from.x + 12, from.y + 1, from.z - 4, area.x + 4, floor - 3, area.z],
      ]);
      await advance(200);
      run.note("after-fight", await members());
    });

    // Supplies: the last tube fires a supply pod, and the squad helps itself from it, nearest first.
    shot("supply", async () => {
      run.note("hold", await order("stop"));
      await advance(20);
      const landing = await read("drop_pod_launcher", 3, "fire");
      run.note("supply-landing", landing);
      const point = (landing.landing ?? "").match(/-?\d+(\.\d+)?/g)?.map(Number) ?? [footprint().x, 72, footprint().maxZ + 6];
      const lift = await ground([point[0] - 12, point[2] + 11], [point[0] - 6, point[2] + 5]);
      const from = { x: point[0] - 12, y: Math.max(point[1], lift) + 5, z: point[2] + 11 };
      await command(`tp ${player} ${from.x} ${from.y} ${from.z}`);
      await hold("supply", 9, 62, from, { x: point[0], y: point[1] + 2, z: point[2] - 1 }, async () => {
        await sleepMs(600);
        run.note("supply-fire", await signal("drop_pod_launcher", 3, "fire"));
      });
      run.note("resupplied", await members());
    });

    // Loot: an empty crate lands and the squad empties the containers in the ruins into it.
    shot("loot", async () => {
      // The crate lands in the middle of the camp, a short carry from every chest, as it only lasts half a minute.
      const area = footprint();
      await stockRooms(server, colony_id, structure, { shot: "createbigcannons:he_shell", count: 3, empty: true });
      await moveTo(area.x - TUBES[3], area.z - TUBE_Z);
      run.note("crate-fire", await signal("drop_pod_launcher", 3, "fire"));
      await advance(70);
      run.note("loot", await order("loot", [
        [area.minX, area.minY, area.minZ], [area.maxX, area.maxY, area.maxZ],
      ]));
      // The ship stands off to the north while the squad works, out of the shot and its shadow off the camp.
      await steer({ x: area.x - 8, z: area.minZ - 40, helm: false });
      const floor = await ground([area.x, area.z]);
      const from = { x: area.x - 6, y: floor + 24, z: area.maxZ + 26 };
      await command(`tp ${player} ${from.x} ${from.y} ${from.z}`);
      let looted = 0;
      await hold("loot", 10, 60, from, { x: area.x, y: floor, z: area.z + 2 }, async () => {
        // A time-lapse: the server runs ahead while the camera rolls.
        const end = Date.now() + 9500;
        while (Date.now() < end) {
          await advance(30);
          looted += 30;
        }
      });
      run.note("looted-ticks", looted);
      run.note("camp-after-loot", await status());
      run.note("squad-after-loot", await members());
    });

    // Where the squad waits to be lifted off: open plain south-west of the camp.
    let EXTRACT = { x: CAMP.x, z: CAMP.z + 30 };
    shot("cleared", async () => {
      const area = footprint();
      EXTRACT = { x: Math.round(area.x) - 4, z: area.maxZ + 14 };
      // The decay runs on: once the chests are empty the camp gives its blocks back to the plain.
      // Past the twelve-thousand-tick grace a camp decays even with loot left behind.
      for (let i = 0; i < 70; i++) {
        const now = await status();
        if (now.gone || now.blocks === 0) break;
        await advance(200);
      }
      run.note("camp-gone", await status());
      // Looted and gone: the squad walks out to where the ship will lift it off.
      run.note("rally", await order("move", [[EXTRACT.x, EXTRACT.z]]));
      const floor = await ground([area.x, area.z]);
      await hold("cleared", 4, 60, { x: area.x - 6, y: floor + 24, z: area.maxZ + 26 }, { x: area.x, y: floor, z: area.z + 2 });
    });

    // Extraction: back over the squad on a helm order, then the rescue winch.
    let basket: number[] = [];
    shot("return", async () => {
      run.note("rallied", await members());
      basket = [EXTRACT.x + 3, EXTRACT.z - 3];
      const target = { x: basket[0] - WINCH.x, z: basket[1] - WINCH.z };
      const at = await pose();
      await helmOrder("return", target, { x: at.x, y: at.y + 50, z: at.z + 40, yaw: 180, pitch: 52 });
      await tick.freeze(server, false);
      await sleepMs(4000);
      await tick.freeze(server, true);
      run.note("over-squad", await moveTo(target.x, target.z));
    });

    shot("lower", async () => {
      const at = await pose();
      const winch = rooms.winch[0];
      const drop = (await read("winch", 0, "lower")).basket?.match(/-?\d+(\.\d+)?/g)?.map(Number) ?? [basket[0], 0, basket[1]];
      basket = [drop[0], drop[2]];
      await command("gamemode creative " + player);
      await command(`tp ${player} ${at.x - 2} ${at.y + 2} ${at.z + 20}`);
      await advance(10);
      await camera.hud(client, true);
      await openRtsTool(client);
      await client.run(FRAME, { x: at.x + 6, y: at.y + 28, z: at.z - 40, yaw: 0, pitch: 34 });
      await advance(40);
      await promoClip(run, client, server, "lower", {
        subject: "The winch card: lower", seconds: 4.5,
        during: async () => {
          await sleepMs(600);
          await client.run(COMMAND, { facility: winch.facility });
          await sleepMs(1200);
          await clickElement(client, { id: "folkways.card.button.lower" });
          await sleepMs(2200);
        },
      });
      run.note("lower", await read("winch", 0, "lower"));
      await tapV(client);
      await command("gamemode spectator " + player);
      await camera.hud(client, false);
      const floor = await ground([basket[0] + 14, basket[1] + 16], [basket[0] + 7, basket[1] + 8]);
      const from = { x: basket[0] + 14, y: floor + 3, z: basket[1] + 16 };
      await command(`tp ${player} ${from.x} ${from.y} ${from.z}`);
      await hold("basket", 6, 64, from, { x: basket[0], y: floor + 16, z: basket[1] });
      for (let i = 0; i < 40 && (await read("winch", 0, "lower")).state !== "Text[value=down]"; i++) await advance(20);
      run.note("lowered", await read("winch", 0, "lower"));
    });

    shot("board", async () => {
      const floor = (await read("winch", 0, "lower")).basket?.match(/-?\d+(\.\d+)?/g)?.map(Number) ?? [basket[0], 72, basket[1]];
      run.note("board-order", await order("move", [[floor[0], floor[2]]]));
      const lift = await ground([floor[0] - 10, floor[2] + 9], [floor[0] - 5, floor[2] + 4]);
      const from = { x: floor[0] - 10, y: Math.max(floor[1], lift) + 3, z: floor[2] + 9 };
      await command(`tp ${player} ${from.x} ${from.y} ${from.z}`);
      await hold("board", 6, 62, from, { x: floor[0], y: floor[1] + 1, z: floor[2] });
      // Residents cannot yet step onto the basket's floor, so the lift with the crew aboard is not filmed.
      run.note("at-basket", await read("winch", 0, "raise"));
    });

    shot("reveal", async () => {
      // The drive turns only on running ticks, so the empty basket is wound in at normal speed off camera.
      run.note("wind-in", await signal("winch", 0, "raise"));
      await tick.freeze(server, false);
      for (let i = 0; i < 40 && (await read("winch", 0, "raise")).state !== "Text[value=stowed]"; i++) await sleepMs(500);
      await tick.freeze(server, true);
      run.note("stowed", await read("winch", 0, "raise"));
      await steer({ x: ORIGIN.x, z: ORIGIN.z, helm: false });
      const at = await pose();
      await command(`tp ${player} ${at.x + 20} ${at.y} ${at.z + 30}`);
      await fly("reveal", 7, 62, [
        [0, at.x + 10, at.y + 2, at.z + 20, at.x, at.y, at.z],
        [7, at.x + 30, at.y + 16, at.z + 44, at.x - 14, at.y - 4, at.z - 18],
      ]);
    });

    for (const [, body] of shots) await body();
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(info);
  }
});

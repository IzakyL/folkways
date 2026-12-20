import { expect, test } from "@playwright/test";
import { camera, input, screen, tick, world } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements } from "../ldlib2";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { runColonyTask } from "../shared/colony/colony-tasks";
import { shipPose } from "../shared/colony/sable-probe";
import { pickRtsTool, tapV } from "../shared/combat/overhead";
import { PROJECT_POINT } from "../shared/combat/rts-fixtures";
import { frames, safeAction, tryCommand } from "../shared/harness/bw-helpers";
import { foundPromoColonyFast } from "./fast-setup";
import { LABELS, LOOK_AT, ZOOM_BAR, ZOOM_BAR_ONLY, ZOOM_GLIDE, openOverheadMapped } from "./overhead-diorama";
import { cinematicWorld, launchPromoPair, promoClip, sleepMs, take, type PromoPair } from "./promo-kit";
import { inspectHelm, stageHelm } from "./sky-helm";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { CENSUS, DUNGEON_PACK, FOOTINGS, PACKS, PLACE, type Box, type Census } from "./sky-dungeon";
import { seatSquad, stageRooms, stations, stockRooms } from "./sky-rooms";
import { stageDeckHands } from "./sky-ship";
import { BOUNDS, SORTIE_SCENE as SCENE } from "./sky-zeppelin";
import { GROUND, GROUNDS, LANDING, GUI_SCALE, SEAT, LOOT_AREA, LOOT_TRACE, MARKS, MENUS, PICK, PODS, READ, REALMS, MOOR, CAST_OFF, CLEAR_PICK, RIDERS, STAND, UNITS,
  SORTIE_VIEW, GROUP_DIAG, fitView, hullBox, type View } from "./sky-sortie";

// The sortie's body, all of it from the player's own view from above: Diorama's map of the region zooms down onto the
// zeppelin, and from there every order goes through the view's marks, menus and the squad's card. The helm takes the
// ship over a When Dungeons Arise bandit village, the gun deck and the bomb bay shell its towers, the squad drops in
// its pods, clears the rest, loots the village's heart, mining its spawners, and is wound back aboard by the rescue
// winch. The cold open is sortie-section.take.ts.

// The deck is nine blocks below the centre of mass. Assemble at cruising height.
const ORIGIN = { x: -40, y: 114, z: 40 };
// The raid's target: a bandit village whose start is in the chunk holding this point. Its layout follows from the
// world seed and the chunk, so every take meets the same village: towers with archers on their roofs, husks in its
// lanes, a score of loot chests and barrels and four hoglin-rider spawners in its heart.
const DUNGEON = { id: "dungeons_arise:bandit_village", x: 16, z: 96 };
// The heart of the village the squad loots, picked from above by two opposite corners: the low corner on the ground
// at its south-west edge, the high one on the roof of the house beyond the north-east tower, so the box reaches from
// the cellars up through the tower's spawner room but stops below its top, where the archers stand and the only way
// down is long enough to strand a squad that ends its order there. It holds the village's four central spawners and
// most of its containers.
const LOW_CORNER = { x: -1, z: 105 };
const HIGH_CORNER = { x: 57, z: 71 };
// The gun's target: the roof of the house over the south-west spawner, where two archers stand. The bombs: the house
// east of the heart, with an archer on its roof. The north-east tower's archers stand under its spire, out of the
// gun's reach. Shells and bombs keep clear of the spawners, so the squad has spawners to mine.
const GUN_TARGET = { x: 33, z: 100 };
const BOMB_TARGET = { x: 55, z: 82 };
// The pods come down on the open plain west of the village.
const DROP_ZONE = { x: -12, z: 88 };
// Where the commander stands on the ground while the squad fights, out of the picture and away from the spawners.
const STAND_AT = { x: -26, z: 58 };
// High enough to clear the village's tallest tower when the hull stands over it, low enough for the winch and pods.
// This is the hull's centre of mass, which the envelope lifts well above the gondola floor.
const CRUISE = 123;
// Where each station stands relative to the hull's pose, measured on the level hull.
const GUN = { x: 17.6, z: 1.9 };
const RACK = { x: -0.4, z: -4.1 };
const TUBES = [-7.4, -3.4, 0.6, 4.6];
const TUBE_Z = 5.9;
// The basket hangs two blocks east and one north of the station.
const BASKET = { x: -5.4, z: -5.1 };
// The middle of the keel corridor's floor in the gondola, relative to the hull's pose.
const DECK = { x: 0.1, y: -9.8, z: 0.9 };
// The view's usual angle: looking north.
const YAW = 180;
const PITCH = 54;
// The GUI at scale 3 on the 1920 by 1080 window: the cards stay readable in the film.
const GUI = { width: 640, height: 360 };
// GLFW's 1 and Escape keys.
const KEY_1 = 49;
const ESCAPE = 256;
const SQUAD_SIZE = 4;

type Vec = { x: number; y: number; z: number };

test("the airship raids a When Dungeons Arise village, every order given from the view from above", async ({}, info) => {
  test.setTimeout(Math.max(info.timeout, 90 * 60_000));
  const run = take("sortie");
  let pair: PromoPair | undefined;
  try {
    pair = await launchPromoPair("sortie", {
      config: "blockwright.toml#promo-sortie-dungeon",
      files: { server: DUNGEON_PACK },
    });
    const { server, client } = pair;
    const player = (await waitForGroundedPlayer(server)).name;
    const command = (line: string) => world.command(server, line);
    const advance = (ticks: number) => tick.sprint(server, ticks);
    const click = (at: { x: number; y: number }, button: "left" | "right" = "left") =>
      input.click(client, { x: at.x, y: at.y }, { button });
    const project = (at: Vec) => client.run(PROJECT_POINT, { at });
    const inside = (p: { x: number; y: number }, margin = 24) =>
      p.x > margin && p.x < GUI.width - margin && p.y > margin && p.y < GUI.height - margin;

    await tryCommand(server, "op " + player);
    await cinematicWorld(server);
    await command("difficulty normal");
    await command("gamerule showDeathMessages false");
    await command("time set 6000");
    await command("gamemode creative " + player);
    await command("forceload add -96 -48 96 144");
    await command(`tp ${player} -40 140 0`);
    await advance(10);
    await safeAction(() => screen.dismiss(client));
    await camera.fov(client, 58);

    // The village, set down before anything else, and given a moment for Lootr to take over its loot chests.
    const village = await server.run(PLACE, DUNGEON);
    await advance(40);
    run.note("village", village);
    const ground = (...at: number[][]) => server.run(GROUND, { at });
    const census = (box: Box): Promise<Census> => server.run(CENSUS, { ...box, player });
    {
      const whole = await census(village);
      run.note("village-census", whole);
      if (!whole.lootr || whole.spawners.length < 4) throw new Error(`Not the village the take expects: ${JSON.stringify(whole)}`);
    }
    // The loot box, from the blocks the two clicks will land on.
    const low = { x: LOW_CORNER.x, y: await ground([LOW_CORNER.x, LOW_CORNER.z]) - 1, z: LOW_CORNER.z };
    const highTop = async () => ({ x: HIGH_CORNER.x, y: await ground([HIGH_CORNER.x, HIGH_CORNER.z]) - 1, z: HIGH_CORNER.z });
    const heartBox = async (): Promise<Box> => {
      const high = await highTop();
      return { min: [Math.min(low.x, high.x), Math.min(low.y, high.y), Math.min(low.z, high.z)],
        max: [Math.max(low.x, high.x), Math.max(low.y, high.y), Math.max(low.z, high.z)] };
    };
    {
      const heart = await heartBox();
      run.note("heart-box", heart);
      run.note("heart-census", await census(heart));
    }
    const area = { minX: Math.min(LOW_CORNER.x, HIGH_CORNER.x), maxX: Math.max(LOW_CORNER.x, HIGH_CORNER.x),
      minZ: Math.min(LOW_CORNER.z, HIGH_CORNER.z), maxZ: Math.max(LOW_CORNER.z, HIGH_CORNER.z) };
    const site = { x: (area.minX + area.maxX) / 2, z: (area.minZ + area.maxZ) / 2 };
    const insideSite = (x: number, z: number, margin: number) =>
      x >= area.minX - margin && x <= area.maxX + margin && z >= area.minZ - margin && z <= area.maxZ + margin;
    const hostiles = async () => (await census(village)).hostileAt.length;

    const scene = await runColonyTask(server, SCENE, { origin: ORIGIN });
    await command(`tp ${player} ${ORIGIN.x} ${ORIGIN.y + 1} ${ORIGIN.z + 1}`);
    await command(`item replace entity ${player} weapon.mainhand with folkways_core:colony_book`);
    const { colony_id } = await foundPromoColonyFast(server, player, scene.members);
    await stageDeckHands(server, player, colony_id, ORIGIN);
    await command("gamemode spectator " + player);
    const corner = (at: number[]) => at.map((v, i) => v + [ORIGIN.x, ORIGIN.y, ORIGIN.z][i]).join(" ");
    // The envelope makes this a large assembly, which outlasts a command's default timeout.
    await world.command(server, `sable assemble area ${corner(BOUNDS.min)} ${corner(BOUNDS.max)}`, { timeoutMs: 120_000 });
    const structure = await server.run(MOOR);
    await advance(15);
    run.note("drives", await stageHelm(server, colony_id, ORIGIN, structure));
    run.note("rooms", await stageRooms(server, colony_id, ORIGIN, structure));
    // Every tube carries a crew pod: the raid needs no supplies.
    run.note("stock", await stockRooms(server, colony_id, structure,
      { shot: "createbigcannons:he_shell", count: 3, supply: false }));
    await advance(60);
    run.note("pods-stocked", await server.run(PODS, { colony: colony_id, structure }));
    const squad = await seatSquad(server, colony_id, structure, player, SQUAD_SIZE) as { squad: string; riders: string[] };
    const squadIds = squad.riders;
    run.note("squad", squad);
    run.note("stations", await stations(server, colony_id, structure));

    const pose = () => shipPose(server, structure);
    const read = (label: string, index: number, part: string) =>
      server.run(READ, { colony: colony_id, structure, label, index, part });
    // The squad's people as they stand, by id: a squad member is in it however its group reads.
    const people_ = async () => (await server.run(RIDERS, { colony: colony_id, ids: squadIds })).filter(p => p.alive);
    const helm = () => inspectHelm(server, colony_id, structure);
    const packs = () => server.run(PACKS, { ids: squadIds });
    const view = (to: View) => client.run(SORTIE_VIEW, to);
    const clip = (name: string, subject: string, seconds: number, during: () => Promise<unknown>) =>
      promoClip(run, client, server, name, { subject, seconds, during });
    const elements = async () => (await panelElements(client)).map(el => el.id).filter(Boolean) as string[];
    const offered = async (id: string) => (await elements()).includes(id);
    const rest = () => input.move(client, { x: GUI.width - 6, y: GUI.height / 2 });
    // A card button pressed, then the pointer taken off it so its tooltip does not stand over the picture.
    const press = async (id: string) => {
      await clickElement(client, { id });
      await rest();
    };
    // Every open menu put away, the last opened first, as Escape does.
    const closeMenus = async () => {
      for (let i = 0; i < 8; i++) {
        const open = await client.run(MENUS);
        if (!open.length) return;
        await input.key(client, { keyCode: ESCAPE });
        await frames(client, 4);
      }
    };
    // A station aboard is worked from its mark: a click on the mark opens its menu beside it, with the station's own
    // controls. Every other menu is put away first, so the button pressed next is this station's.
    const selectStation = async (label: string, index: number, expectId: string) => {
      // Stations west to east, as the take's other station tasks count them.
      const station = [...(await stations(server, colony_id, structure))[label]].sort((a, b) => a.local[0] - b.local[0])[index];
      await closeMenus();
      for (let i = 0; i < 12; i++) {
        const mark = (await client.run(MARKS)).find(one => one.id === station.facility && !one.edge && !one.hidden);
        if (mark) {
          await input.move(client, { x: mark.x, y: mark.y });
          await sleepMs(350);
          await click({ x: mark.x, y: mark.y });
          await sleepMs(600);
          if (await offered(expectId)) return { mark: [mark.x, mark.y] };
        }
        await frames(client, 6);
      }
      throw new Error(`The ${label} ${index} mark opened no menu offering ${expectId}`);
    };
    // The squad's group card, recalled with its key as a player would.
    const recall = () => input.key(client, { keyCode: KEY_1 });
    // A box dragged round the given points, as a player picks a group of residents.
    const dragAround = async (points: Vec[], pad = 14) => {
      const pixels = await Promise.all(points.map(project));
      const xs = pixels.map(p => p.x), ys = pixels.map(p => p.y);
      const from = { x: Math.min(...xs) - pad, y: Math.min(...ys) - pad };
      const to = { x: Math.max(...xs) + pad, y: Math.max(...ys) + pad };
      await input.drag(client, { from, to, steps: 14 });
      return { from, to };
    };
    // A live session keeps operating while it holds the last destination. Only a new routine result
    // confirms this particular click was accepted. Between clips the world advances in explicit steps.
    const awaitOrder = async (leg: string, name: string, previous: unknown, filming: boolean) => {
      for (let i = 0; i < 16; i++) {
        if (filming) await sleepMs(150);
        else await advance(3);
        const state = await helm();
        if (state.orderTick === previous) continue;
        run.note(leg + "-order", state);
        if (state.orderName === name && state.orderEnd === "done" && state.operating) return true;
        throw new Error(`${leg}: helm rejected ${name}: ${JSON.stringify(state)}`);
      }
      return false;
    };
    const selectHull = async () => {
      await closeMenus();
      if (await offered("folkways.card.button.hold")) return;
      const at = await pose();
      await click(await project({ x: at.x, y: at.y + 6, z: at.z }));
      await rest();
      await sleepMs(500);
      await expect.poll(() => offered("folkways.card.button.hold")).toBe(true);
    };
    type Destination = { x: number; z: number };
    const helmOrder = async (leg: string, target: Destination, shot?: { name: string; subject: string; seconds: number }) => {
      const at = await pose();
      const floor = await ground([target.x, target.z]);
      const goal = { x: Math.floor(target.x) + .5, y: floor, z: Math.floor(target.z) + .5 };
      const panorama = orderView(at, goal, leg === "helm");
      await view(shot ? panorama : shipView(at, 112));
      await frames(client, 6);
      const order = async () => {
        // A facility menu leaves the current squad selected. Clear it so right-click targets the helm.
        if (await offered("folkways.rts.unit.move")) await input.key(client, { keyCode: ESCAPE });
        await selectHull();
        if (!shot) await advance(5);
        const previous = (await helm()).orderTick;
        // Reframe from the other side if the card or a tool covers the destination.
        for (const offset of [0, 180, 90, -90]) {
          if (!shot || offset !== 0) {
            await view({ focus: goal, yaw: panorama.yaw + offset, pitch: 80, distance: 65 });
            await frames(client, 6);
          }
          const spot = await project(goal);
          if (!inside(spot)) continue;
          await input.move(client, spot);
          await sleepMs(250);
          if (!await client.run(CLEAR_PICK, { x: spot.x, y: spot.y, goal })) continue;
          run.note(leg + "-click", { at, target, spot });
          await click(spot, "right");
          // Scenery or a passing entity can intercept a ground pick. Try another view only
          // when the helm received nothing. A rejected order always fails the take.
          if (await awaitOrder(leg, "fly", previous, !!shot)) {
            if (offset && leg === "helm") await view(panorama);
            return;
          }
        }
        throw new Error(`${leg}: no clear ground pick for ${JSON.stringify(goal)}`);
      };
      if (!shot) return order();
      await clip(shot.name, shot.subject, shot.seconds, async () => {
        await sleepMs(900);
        await order();
        await sleepMs(shot.seconds * 1000 - 2000);
      });
    };
    const arrive = async (leg: string, target: Destination) => {
      const samples = [];
      let stable = 0;
      for (let i = 0; ; i++) {
        const at = await pose();
        const distance = Math.hypot(at.x - target.x, at.z - target.z);
        samples.push({ at, distance });
        stable = distance < 1.5 && Math.abs(at.y - CRUISE) < 3 ? stable + 1 : 0;
        if (stable >= 3 || i === 90) {
          const state = await helm();
          run.note(leg + "-arrival", { target, samples, state });
          if (!state.operating || stable < 3) {
            throw new Error(`${leg}: failed to hold ${JSON.stringify(target)} at ${JSON.stringify(at)}: ${JSON.stringify(state)}`);
          }
          return at;
        }
        await advance(20);
      }
    };
    const shipView = (at: Vec, distance: number): View => ({
      focus: { x: at.x, y: at.y - 10, z: at.z }, distance, yaw: YAW, pitch: PITCH,
    });
    // The whole hull and a spot on the ground under its order in one frame: turned toward square on to the line between
    // them, and low enough to stay under the clouds.
    const orderView = (at: Vec, spot: Vec, includeFlight: boolean): View => {
      const across = Math.atan2(spot.z - at.z, spot.x - at.x) * 180 / Math.PI;
      // Turned at most 30 degrees off north: further round, the hull shows its end rather than its side.
      const off = (a: number) => ((a - YAW) % 360 + 540) % 360 - 180;
      const square = [across, across + 180].reduce((a, b) => Math.abs(off(a)) <= Math.abs(off(b)) ? a : b);
      const yaw = YAW + Math.max(-30, Math.min(30, off(square)));
      const points = [...hullBox(at), { ...spot, y: spot.y - 2 }, { ...spot, y: spot.y + 4 }];
      if (includeFlight) points.push(...hullBox({ ...spot, y: at.y }));
      let fitted = fitView(points, yaw, 42, { left: .08, right: .92, top: .12, bottom: .9 });
      for (let pitch = 38; pitch >= 26 && fitted.focus.y + Math.sin(pitch * Math.PI / 180) * fitted.distance > 170; pitch -= 4) {
        fitted = fitView(points, yaw, pitch, { left: .08, right: .92, top: .12, bottom: .9 });
      }
      return fitted;
    };
    const landing = async (index: number) => {
      const text = (await read("drop_pod_launcher", index, "fire")).landing ?? "";
      const [x, y, z] = text.match(/-?\d+(\.\d+)?/g)?.map(Number) ?? [];
      return { x, y, z };
    };
    // The village's heart as the view frames it: its corners on the ground and its tower tops.
    const heartPoints = async () => {
      const floor = await ground([LOW_CORNER.x, LOW_CORNER.z]);
      const top = (await highTop()).y;
      return [{ x: area.minX, y: floor, z: area.minZ }, { x: area.maxX, y: floor, z: area.maxZ },
        { x: area.minX, y: floor, z: area.maxZ }, { x: area.maxX, y: top, z: area.minZ }];
    };

    // The player sits aboard, in a seat in the keel corridor, and commands from there: Launch needs a commander
    // aboard, and a seat keeps them there however the hull moves.
    const seat = (place: boolean) => server.run(SEAT, { structure, origin: [ORIGIN.x, ORIGIN.y, ORIGIN.z],
      cell: [-4, 1, 1], player, place });
    await command("gamemode creative " + player);
    // Every recipe known up front, so no unlock toast crosses the picture.
    await tryCommand(server, `recipe give ${player} *`);
    run.note("seat", await seat(true));
    await tick.freeze(server, false);
    await sleepMs(1500);
    await tick.freeze(server, true);
    run.note("seated", await server.run(REALMS, { player, colony: colony_id }));

    // Opening: Diorama's map of the region, then down the zoom bar through the tabletop to the zeppelin.
    await camera.hud(client, false);
    await openOverheadMapped(server, client, 20);
    await client.run(LABELS, { shown: false });
    await frames(client, 5);
    await client.run(ZOOM_BAR_ONLY);
    await client.run(LOOK_AT, { x: -4, y: 100, z: 72 });
    const stops = await client.run(ZOOM_BAR, {});
    const far = stops.map + (1 - stops.map) * .26;
    const ship = await shipPose(server, structure);
    await client.run(ZOOM_BAR, { to: far });
    await input.move(client, { x: 2, y: 2 });
    await sleepMs(1500);
    await clip("map", "Diorama's map zooms down the bar onto the zeppelin and the village beside it", 10, async () => {
      await sleepMs(900);
      await client.run(ZOOM_GLIDE, { from: far, to: stops.flat + (stops.map - stops.flat) * .55, seconds: 7.5,
        toward: { x: Math.round(ship.x), y: 125, z: Math.round(ship.z) } });
      await sleepMs(8800);
    });
    run.note("zoom", { stops, far });
    // The same view with its tools back: closed and opened again where the zoom left it, then the control mode with
    // the marks over the colony's things.
    run.note("map-end", await client.run(SORTIE_VIEW, { read: true }));
    await tapV(client);
    await tapV(client);
    await screen.waitFor(client, "OverheadScreen", { timeoutMs: 8_000 });
    await pickRtsTool(client);
    await client.run(LABELS, { shown: true });
    await client.run(GUI_SCALE, { scale: 3 });
    await view({ focus: { x: ship.x, y: ship.y - 8, z: ship.z }, distance: 62, yaw: YAW, pitch: PITCH });
    await rest();
    await client.run(QUIET_TOASTS);
    await frames(client, 20);

    // Bring the drives online at the mooring. Cast off only once the gas supports the hull.
    await selectHull();
    const beforeHold = await helm();
    await press("folkways.card.button.hold");
    if (!await awaitOrder("launch", "hold", beforeHold.orderTick, false)) {
      // The first click can miss while the hull card settles. Retry only an unanswered order.
      await selectHull();
      await press("folkways.card.button.hold");
      expect(await awaitOrder("launch", "hold", beforeHold.orderTick, false)).toBe(true);
    }
    let warm = await helm();
    for (let i = 0; i < 90 && warm.operating && Number(warm.liftRatio) < .97; i++) {
      await advance(20);
      warm = await helm();
    }
    run.note("warmed", warm);
    expect(warm.operating).toBe(true);
    expect(Number(warm.liftRatio)).toBeGreaterThanOrEqual(.97);
    await closeMenus();
    await server.run(CAST_OFF, { structure });
    await advance(60);
    run.note("cruise", await arrive("launch", ship));

    // 01 The helm: select the hull and right-click the plain west of the village, the gun's range off its target.
    const gunAt = { x: GUN_TARGET.x, y: await ground([GUN_TARGET.x, GUN_TARGET.z]), z: GUN_TARGET.z };
    const target = { x: gunAt.x - 60 - GUN.x, z: gunAt.z - GUN.z };
    await helmOrder("helm", target, { name: "helm", subject: "Select the zeppelin, right-click where the helm should take it", seconds: 8 });
    await clip("flight", "The helm flies the zeppelin across the frame to the village", 16, () => sleepMs(15800));
    run.note("arrived", await arrive("helm", target));
    run.note("hostiles-before-strike", await hostiles());

    // 02 The gun deck: its mark opens its menu; Aim picks the archers' roof, then Fire.
    {
      // The gun deck's mark and the roof in one picture, kept through the salvo: a menu stands by its mark, and goes
      // with it when the mark leaves the screen.
      const gun = (await stations(server, colony_id, structure)).gun_deck[0].world;
      await view(fitView([{ x: gun[0], y: gun[1], z: gun[2] }, { x: gunAt.x - 8, y: gunAt.y - 12, z: gunAt.z - 6 },
        { x: gunAt.x + 8, y: gunAt.y, z: gunAt.z + 8 }], YAW, 44, { left: .16, right: .84, top: .22, bottom: .86 }));
      await advance(20);
      await clip("aim", "The gun deck's mark opens its menu; Aim, then a click on the archers' roof", 8, async () => {
        await sleepMs(700);
        run.note("gun-select", await selectStation("gun_deck", 0, "folkways.card.target.aim"));
        await sleepMs(900);
        await clickElement(client, { id: "folkways.card.target.aim" });
        await sleepMs(700);
        // The roof's top face, where a click finds footing for the gun's ground pick.
        await click(await project({ x: gunAt.x + .5, y: gunAt.y, z: gunAt.z + .5 }));
        await sleepMs(3500);
      });
      run.note("aim", await read("gun_deck", 0, "fire"));
      for (let i = 0; i < 30 && (await read("gun_deck", 0, "fire")).busy !== "Bool[on=false]"; i++) await advance(20);
      // A salvo: Fire again each time the crew has the gun loaded, until the ready rack's three shells are spent.
      const shots: string[] = [];
      await clip("fire", "Fire from the menu, three times; the shells land on the archers' roof", 12, async () => {
        await sleepMs(900);
        await press("folkways.card.button.fire");
        shots.push("1");
        const end = Date.now() + 10500;
        while (Date.now() < end && shots.length < 3) {
          await sleepMs(400);
          const gun = await read("gun_deck", 0, "fire");
          if (gun.busy === "Bool[on=false]" && gun.ammo !== "Real[value=0.0]" && Date.now() < end - 2500) {
            // A later shot is a bonus: a menu the camera has lost leaves the salvo short rather than the take.
            shots.push(await press("folkways.card.button.fire").then(() => gun.ammo, e => `missed: ${String(e).slice(0, 120)}`));
          }
        }
        await sleepMs(Math.max(0, end - Date.now()));
      });
      run.note("shots", shots);
      run.note("fired", await read("gun_deck", 0, "fire"));
      await closeMenus();
      run.note("hostiles-after-gun", await hostiles());
    }

    // 03 The bomb bay: the helm brings the bay over the house east of the heart, then its menus release the racks.
    {
      const bombAt = { x: BOMB_TARGET.x, y: await ground([BOMB_TARGET.x, BOMB_TARGET.z]), z: BOMB_TARGET.z };
      const over = { x: bombAt.x - RACK.x, z: bombAt.z - RACK.z };
      await helmOrder("bomb", over, { name: "bomb-helm", subject: "A helm order over the village", seconds: 6 });
      run.note("over-target", await arrive("bomb", over));
      const at = await pose();
      await view({ focus: { x: bombAt.x, y: bombAt.y + 10, z: bombAt.z }, distance: 72, yaw: YAW, pitch: 58 });
      await advance(10);
      await clip("bomb", "The bomb bay's marks: release both racks over the house", 8, async () => {
        await sleepMs(700);
        run.note("bomb-select", await selectStation("bomb_bay", 0, "folkways.card.button.release"));
        await sleepMs(600);
        await press("folkways.card.button.release");
        await sleepMs(900);
        run.note("bomb-select-1", await selectStation("bomb_bay", 1, "folkways.card.button.release"));
        await sleepMs(500);
        await press("folkways.card.button.release");
        await sleepMs(4800);
      });
      await closeMenus();
      run.note("bomb-at", at);
      await advance(40);
      run.note("hostiles-after-bombs", await hostiles());
      run.note("heart-after-strike", await census(await heartBox()));
    }

    // 04 The squad: a box round the pod bay picks the riders, and their card offers Launch.
    {
      const middle = (TUBES[1] + TUBES[2]) / 2;
      const launch = { x: DROP_ZONE.x - middle, z: DROP_ZONE.z - TUBE_Z };
      await helmOrder("drop", launch);
      await arrive("drop", launch);
      await closeMenus();
      run.note("reseat", await seat(false));
      run.note("pods", await server.run(PODS, { colony: colony_id, structure }));
      const at = await pose();
      const bay = TUBES.map(x => ({ x: at.x + x, y: at.y + DECK.y + 1.5, z: at.z + TUBE_Z }));
      await view({ focus: { x: at.x, y: at.y + DECK.y, z: at.z + 6 }, distance: 62, yaw: YAW, pitch: 56 });
      await advance(20);
      await closeMenus();
      const standOnPlain = async () => {
        for (let i = 0; i < 5; i++) {
          run.note("stand", await server.run(STAND, { player, x: STAND_AT.x, y: await ground([STAND_AT.x, STAND_AT.z]),
            z: STAND_AT.z }));
          await advance(10);
          if (String((await server.run(REALMS, { player, colony: colony_id })).player).startsWith("Dimension")) break;
        }
      };
      // A loaded pod can already be tracked in the overworld while the commander is still seated aboard.
      // Put the commander in the riders' realm before filming the selection.
      const realms = await server.run(REALMS, { player, colony: colony_id });
      if (String(realms.player).startsWith("Frame") && Array.isArray(realms.squad)
          && realms.squad.length === squadIds.length && realms.squad.every(rider => rider.startsWith("Dimension"))) {
        await standOnPlain();
      }
      let ready = false;
      for (let i = 0; i < 20 && !ready; i++) {
        if (i % 2) await client.run(PICK, { residents: squad.riders });
        else await dragAround(bay, 20);
        await advance(10);
        await sleepMs(300);
        ready = await offered("folkways.rts.unit.launch");
      }
      run.note("launch-offered", ready);
      run.note("realms", await server.run(REALMS, { player, colony: colony_id }));
      const drops = await Promise.all(TUBES.map((_, i) => landing(i)));
      run.note("landings", drops);
      // The bay and the ground under it in one picture, so the pods fall the whole way in sight.
      const drop = fitView([...bay, ...drops.flatMap(d => [{ ...d, x: d.x - 3 }, { ...d, x: d.x + 3 }])], YAW, 34,
        { left: .12, right: .88, top: .1, bottom: .88 });
      // Put the pick away, so the shot shows it made.
      await click({ x: 40, y: 300 });
      await view(drop);
      await advance(5);
      await clip("launch", "Box the riders in the pod bay; their squad card offers Launch, and the pods drop", 9, async () => {
        await sleepMs(700);
        run.note("launch-drag", await dragAround(bay, 20));
        await sleepMs(1200);
        if (!(await offered("folkways.rts.unit.launch"))) {
          run.note("launch-pick-fallback", true);
          await client.run(PICK, { residents: squad.riders });
        }
        await press("folkways.rts.unit.launch");
        await sleepMs(6400);
      });
      run.note("landed", await people_());
      // The view orders only units in the commander's own realm: aboard, the riders; on the ground, the squad. The
      // commander's body steps down to the plain north-west of the village, out of the picture, to command it there.
      await standOnPlain();
      run.note("grounded", await server.run(REALMS, { player, colony: colony_id }));
    }

    // 05 Attack: the squad, out of its pods, attack-moves into the village's heart. The hull stands off to the west
    // from here on, its shadow clear of the village.
    const standOff = { x: area.minX - 52, z: site.z };
    {
      await helmOrder("stand-off", standOff);
      run.note("clear", await arrive("stand-off", standOff));
      await closeMenus();
      const people = await people_();
      // An open lane in the heart, where a click finds the ground rather than a roof, nearest the defenders still on
      // their feet in the lanes.
      const lane = await (async () => {
        const cells: number[][] = [];
        for (let x = area.minX; x <= area.maxX; x++) for (let z = area.minZ; z <= area.maxZ; z++) cells.push([x, z]);
        const heights = await server.run(GROUNDS, { at: cells });
        const top = new Map(cells.map((c, i) => [c.join(), heights[i]]));
        const foes = (await census(village)).hostileAt.filter(at => at[1] <= low.y + 8 && insideSite(at[0], at[2], 8));
        const aim = foes.length ? { x: foes.reduce((t, f) => t + f[0], 0) / foes.length, z: foes.reduce((t, f) => t + f[2], 0) / foes.length }
          : site;
        let best: Vec | undefined;
        for (const [x, z] of cells) {
          const h = top.get([x, z].join())!;
          const around = [[1, 0], [-1, 0], [0, 1], [0, -1], [1, 1], [-1, -1]].map(([dx, dz]) => top.get([x + dx, z + dz].join()));
          if (h > low.y + 5 || around.some(n => n === undefined || Math.abs(n - h) > 1)) continue;
          if (!best || Math.hypot(x - aim.x, z - aim.z) < Math.hypot(best.x - aim.x, best.z - aim.z)) best = { x, y: h, z };
        }
        run.note("attack-foes", foes);
        return best ?? { x: Math.round(site.x), y: await ground([site.x, site.z]), z: Math.round(site.z) };
      })();
      run.note("attack-at", lane);
      // Keep both loot corners in the attack frame through the fight and the whole haul.
      await view(fitView([...people, lane, ...(await heartPoints())], YAW, 56,
        { left: .1, right: .72, top: .16, bottom: .86 }));
      await clip("attack", "Attack with the squad's card, into the village", 10, async () => {
        await sleepMs(800);
        if (!(await offered("folkways.rts.unit.attack"))) {
          await dragAround(people.map(p => ({ x: p.x, y: p.y + 1, z: p.z })));
          await sleepMs(700);
        }
        await press("folkways.rts.unit.attack");
        await sleepMs(500);
        await click(await project({ x: lane.x + .5, y: lane.y, z: lane.z + .5 }));
        await sleepMs(1200);
        // Ctrl+1 lets the commander recall this squad after selecting a station.
        await input.key(client, { keyCode: KEY_1, modifiers: ["ctrl"] });
        await rest();
        await sleepMs(6800);
      });
      // The fight, sped up: the server runs ahead while the camera rolls, until the village's defenders are down.
      let left = await hostiles();
      await clip("fight", "The fight, sped up", 12, async () => {
        const end = Date.now() + 11500;
        while (Date.now() < end && left > 0) {
          await advance(20);
          left = await hostiles();
        }
      });
      run.note("hostiles-after-fight", left);
      run.note("after-fight", await people_());
      run.note("units-after-fight", await client.run(UNITS));
    }

    // 06 Loot area: the squad recalled from its card, Loot area, then the two corners of the village's heart.
    const heart = await heartBox();
    // Counted a little beyond the planned box: a corner's click may land a block off, and the count is cut down to the
    // box the order really covers once it is given.
    const counted = await census({ min: heart.min.map(v => v - 3), max: heart.max.map(v => v + 3) });
    const packsBefore = await packs();
    run.note("loot-box", heart);
    let ordered: number[] = [];
    {
      const high = await highTop();
      await advance(5);
      await clip("loot", "Select the squad, Loot area, and click the heart's low and high corners", 8, async () => {
        await tick.freeze(server, true);
        await sleepMs(700);
        // The squad comes back from its group card, whole.
        await recall();
        await sleepMs(900);
        run.note("loot-recalled", { offered: await offered("folkways.rts.unit.loot"), units: await client.run(UNITS) });
        await press("folkways.rts.unit.loot");
        await sleepMs(800);
        const first = await project({ x: low.x + .5, y: low.y + 1, z: low.z + .5 });
        await input.move(client, first);
        await sleepMs(300);
        await click(first);
        await sleepMs(900);
        const second = await project({ x: high.x + .5, y: high.y + 1, z: high.z + .5 });
        await input.move(client, second);
        await sleepMs(900);
        await click(second);
        await rest();
        await sleepMs(2400);
      });
      ordered = (await server.run(LOOT_AREA, { colony: colony_id, resident: squadIds[0] })).slice(0, 6);
      run.note("loot-area", ordered);
      if (ordered.length !== 6 || [0, 1, 2].some(i => Math.abs(ordered[i] - heart.min[i]) > 3
          || Math.abs(ordered[i + 3] - heart.max[i]) > 3)) {
        throw new Error(`The loot order covers ${JSON.stringify(ordered)}, not the heart ${JSON.stringify(heart)}`);
      }
    }
    const lootBox: Box = { min: ordered.slice(0, 3), max: ordered.slice(3) };
    const within = (at: number[]) => at.every((v, i) => v >= lootBox.min[i] && v <= lootBox.max[i]);
    const before = { containers: counted.containers.filter(c => within(c.at)), spawners: counted.spawners.filter(within),
      items: counted.containers.filter(c => within(c.at)).reduce((t, c) => t + c.items, 0) };
    run.note("loot-before", { census: before, packs: packsBefore, hostiles: counted.hostileAt });

    // 07 The squad works through the heart, sped up: containers into its packs, spawners mined.
    {
      let looted = 0;
      const done = async () => (await server.run(LOOT_AREA, { colony: colony_id, resident: squadIds[0] })).length === 0;
      const trace: string[] = [];
      await advance(5);
      await clip("carry", "The squad packs the heart's loot and mines its spawners, sped up", 18, async () => {
        const start = Date.now();
        while (looted < 8000 && Date.now() - start < 17500 && !(await done())) {
          await advance(40);
          looted += 40;
          if (looted % 200 === 0) trace.push(`${looted} ${await server.run(LOOT_TRACE, { colony: colony_id, resident: squadIds[0], player })}`);
          const delay = start + looted * 2 - Date.now();
          if (delay > 0) await sleepMs(delay);
        }
      });
      // Whatever the camera did not see through finishes off it, so the count is of the whole order.
      while (looted < 12000 && !(await done())) {
        await advance(100);
        looted += 100;
        if (looted % 200 === 0) trace.push(`${looted} ${await server.run(LOOT_TRACE, { colony: colony_id, resident: squadIds[0], player })}`);
      }
      run.note("loot-trace", trace);
      const after = await census(lootBox);
      const packsAfter = await packs();
      run.note("looted-ticks", looted);
      run.note("loot-after", { census: after, packs: packsAfter, hostiles: (await census(village)).hostileAt });
      run.note("group-after-loot", await server.run(GROUP_DIAG, { colony: colony_id, resident: squadIds[0] })
        .catch(e => String(e).slice(0, 400)));
      const taken = before.items - after.items;
      const gained = packsAfter.items - packsBefore.items;
      const result = { taken, gained, itemsBefore: before.items, itemsAfter: after.items, free: packsAfter.free,
        spawnersBefore: before.spawners.length, spawnersAfter: after.spawners.length };
      run.note("loot-result", result);
      run.note("loot-leftovers", {
        squad: (await people_()).map(p => [Math.floor(p.x), Math.floor(p.y), Math.floor(p.z)]),
        footings: await server.run(FOOTINGS, { at: [...after.containers.filter(c => c.items > 0).map(c => c.at),
          ...after.spawners] }),
      });
      if (taken <= 0 || taken !== gained) throw new Error(`Loot unaccounted for: ${JSON.stringify(result)}`);
      // A stop the squad cannot reach (a chest up a ladder-only tower, say) is set aside rather than waited on, so
      // loot can stay behind; the order itself must still have run to its end.
      if (!(await done())) throw new Error(`The loot order did not finish: ${JSON.stringify(result)}`);
      if (before.spawners.length === 0 || after.spawners.length !== 0) throw new Error(`Spawners left standing: ${JSON.stringify(result)}`);
    }

    // 08 Extraction: the helm brings the winch over the squad where it finished looting, the basket comes down,
    // the squad steps on and the winch winds it in.
    {
      const waiting = await people_();
      const centre = { x: waiting.reduce((t, p) => t + p.x, 0) / waiting.length,
        z: waiting.reduce((t, p) => t + p.z, 0) / waiting.length };
      // Prefer a nearby clearing with space for the whole squad around the basket.
      // Sample the ground once so we can search between the compass rays as well.
      const cells: number[][] = [];
      const radius = 52;
      const width = 2 * radius + 1;
      for (let x = -radius; x <= radius; x++) for (let z = -radius; z <= radius; z++) {
        cells.push([Math.round(centre.x) + x, Math.round(centre.z) + z]);
      }
      const heights = await server.run(GROUNDS, { at: cells });
      const levelPatch = (index: number, span: number) => {
        const [x, z] = cells[index];
        if (heights[index] > low.y + 5) return false;
        if (Math.abs(x - Math.round(centre.x)) > radius - 3 || Math.abs(z - Math.round(centre.z)) > radius - 3) return false;
        for (let i = -span; i <= span; i++) for (let j = -span; j <= span; j++) {
          if (heights[index + i * width + j] !== heights[index]) return false;
        }
        return true;
      };
      // Keep the longest walk short even when looters finish on opposite sides of the village.
      const patches = cells.map((_, i) => i).filter(i => levelPatch(i, 1));
      const rank = (i: number) => Math.max(...waiting.map(p =>
        Math.hypot(cells[i][0] - p.x, cells[i][1] - p.z))) + (levelPatch(i, 2) ? 0 : 8);
      patches.sort((a, b) => rank(a) - rank(b));
      const sites = patches.map(i => [cells[i][0], heights[i], cells[i][1]]);
      const patch = patches[await server.run(LANDING, { ids: squadIds, sites })];
      if (patch === undefined) throw new Error("No reachable level landing site near the squad");
      const drop = { x: cells[patch][0] + .5, z: cells[patch][1] + .5 };
      run.note("drop", drop);
      const over = { x: drop.x - BASKET.x, z: drop.z - BASKET.z };
      const floor = await ground([drop.x, drop.z]);
      // Place the ground order before the hull and basket cover the pickup point.
      const rendezvous = { ...drop, y: floor };
      await view({ focus: rendezvous, distance: 38, yaw: YAW, pitch: 68 });
      const assemble = async () => {
        await closeMenus();
        await recall();
        await sleepMs(500);
        await press("folkways.rts.unit.move");
        await sleepMs(300);
        // Only change sides if the landing site is obscured.
        for (const offset of [0, 180, 90, -90]) {
          if (offset) await view({ focus: rendezvous, distance: 38, yaw: YAW + offset, pitch: 82 });
          await frames(client, 6);
          const spot = await project(rendezvous);
          if (!inside(spot) || !await client.run(CLEAR_PICK, { x: spot.x, y: spot.y, goal: rendezvous })) continue;
          await click(spot);
          await rest();
          return;
        }
        throw new Error(`No clear ground pick for the extraction order at ${JSON.stringify(rendezvous)}`);
      };
      await clip("board", "Recall the squad and assemble at the landing site", 9, async () => {
        await sleepMs(1300);
        await assemble();
        await sleepMs(6800);
      });
      for (let i = 0; i < 120; i++) {
        const people = await people_();
        if (people.length === SQUAD_SIZE && people.every(p => Math.abs(p.x - drop.x) < 3.4
          && Math.abs(p.z - drop.z) < 3.4 && Math.abs(p.y - floor) <= 1)) break;
        if (i % 30 === 0) {
          const state = await server.run(GROUP_DIAG, { colony: colony_id, resident: squadIds[0] });
          run.note(`approach-${i}`, state);
          if (state.phase === "IDLE" || state.phase === "HOLDING") await assemble();
        }
        await advance(10);
      }
      run.note("rendezvous", await people_());
      await click({ x: GUI.width * .3, y: GUI.height * .72 });
      await helmOrder("return", over, { name: "return", subject: "A helm order brings the winch over the squad", seconds: 7 });
      run.note("over-squad", await arrive("return", over));
      // The winch's room and the ground under it in one picture, for the mark on the station.
      const hoist: View = { focus: { x: drop.x, y: floor + 26, z: drop.z }, distance: 78, yaw: YAW, pitch: 30 };
      await view(hoist);
      await advance(10);
      await clip("lower", "The winch's mark opens its menu: lower the basket", 9, async () => {
        await sleepMs(600);
        run.note("winch-select", await selectStation("winch", 0, "folkways.card.button.lower"));
        await sleepMs(600);
        await press("folkways.card.button.lower");
        await sleepMs(7000);
      });
      for (let i = 0; i < 40 && (await read("winch", 0, "lower")).state !== "Text[value=down]"; i++) await advance(20);
      const basket = (await read("winch", 0, "lower")).basket?.match(/-?\d+(\.\d+)?/g)?.map(Number) ?? [drop.x, floor, drop.z];
      run.note("lowered", basket);
      // The winch counts nearby mobs too. Wait for the four ordered residents on the basket floor.
      const aboardBasket = async () => {
        const people = await people_();
        return people.length === SQUAD_SIZE && people.every(p => Math.abs(p.y - basket[1]) <= .5
          && Math.abs(p.x - basket[0]) < 1.5 && Math.abs(p.z - basket[2]) < 1.5);
      };
      for (let i = 0; i < 120 && !(await aboardBasket()); i++) await advance(10);
      run.note("by-basket", { basket, people: await people_(), winch: await read("winch", 0, "raise") });
      await clip("raise", "The winch's menu: raise the basket with the squad aboard, all the way into the hull", 16, async () => {
        await sleepMs(1100);
        run.note("winch-select-raise", await selectStation("winch", 0, "folkways.card.button.raise"));
        await sleepMs(150);
        await press("folkways.card.button.raise");
        await sleepMs(1500);
        run.note("raising", await read("winch", 0, "raise"));
        await sleepMs(13000);
      });
      for (let i = 0; i < 30 && (await read("winch", 0, "raise")).state !== "Text[value=stowed]"; i++) await advance(20);
      const raised = await read("winch", 0, "raise");
      run.note("raised", raised);
      expect(raised.state).toBe("Text[value=stowed]");
      const afterRecovery = await helm();
      run.note("recovery-helm", afterRecovery);
      expect(afterRecovery.operating).toBe(true);
      const hull = await pose();
      const end = await server.run(RIDERS, { colony: colony_id, ids: squadIds });
      run.note("squad-end", { hull, end });
      // Aboard: inside the hull's box, from the keel up.
      const stranded = end.filter(p => !p.alive || Math.abs(p.x - hull.x) > 46 || Math.abs(p.z - hull.z) > 18
        || p.y < hull.y - 16 || p.y > hull.y + 30);
      if (end.length !== SQUAD_SIZE || stranded.length) {
        throw new Error(`Not all of the squad came back aboard: ${JSON.stringify({ hull, stranded })}`);
      }
    }

    // 09 Hold the final overview of the looted village and the zeppelin beyond.
    {
      const floor = await ground([site.x, site.z]);
      await closeMenus();
      await click({ x: GUI.width * .3, y: GUI.height * .72 });
      await view({ focus: { x: site.x - 20, y: floor + 14, z: site.z + 10 }, distance: 140, yaw: YAW, pitch: 36 });
      await advance(5);
      await clip("end", "The looted village", 9, () => sleepMs(8800));
    }
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(info);
  }
});

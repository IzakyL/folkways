import { expect, test } from "@playwright/test";
import { camera, input, screen, tick, world } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements } from "../ldlib2";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { runColonyTask } from "../shared/colony/colony-tasks";
import { shipPose } from "../shared/colony/sable-probe";
import { pickRtsTool } from "../shared/combat/overhead";
import { PROJECT_POINT } from "../shared/combat/rts-fixtures";
import { frames, safeAction, tryCommand } from "../shared/harness/bw-helpers";
import { foundPromoColonyFast } from "./fast-setup";
import { LABELS, openOverheadMapped } from "./overhead-diorama";
import { cinematicWorld, launchPromoPair, promoClip, sleepMs, take, type PromoPair } from "./promo-kit";
import { inspectHelm, stageHelm } from "./sky-helm";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { FILM_LOOK } from "../shared/capture/shaders";
import { FOES } from "./sortie-landing";
import { LENS, UNLENS, fitLens, type Lens } from "./sortie-lens";
import { CENSUS, DUNGEON_PACK, FOOTINGS, PACKS, PLACE, DISMISS, FACILITIES, FOES_LEFT, SHELTER, WAKE, type Box, type Census } from "./sky-dungeon";
import { seatSquad, stageRooms, stations, stockRooms } from "./sky-rooms";
import { stageDeckHands } from "./sky-ship";
import { BOUNDS, SORTIE_SCENE as SCENE } from "./sky-zeppelin";
import { GROUND, GROUNDS, LANDING, GUI_SCALE, SEAT, LOOT_AREA, LOOT_TRACE, MARKS, MENUS, PICK, PODS, READ, REALMS, MOOR, CAST_OFF, CLEAR_PICK, RIDERS, STAND, UNITS,
  SORTIE_VIEW, GROUP_DIAG, hullBox, type View } from "./sky-sortie";

// The sortie's body, all of it from the player's own view from above and at one angle: Diorama's map of the region zooms
// straight down onto the zeppelin over a bandit town, and from there every order goes through the view's marks, menus and
// the squad's card. The gun deck shells the town house by house as the helm brings the ship on from the west, the squad
// drops into the open ground in its middle, clears it, loots the east village's heart, mining its spawners, and is wound
// back aboard by the rescue winch. The cold open is sortie-section.take.ts.

// The deck is nine blocks below the centre of mass. Assemble at cruising height, on the gun's first station.
const ORIGIN = { x: -136, y: 114, z: 100 };
// The raid's target: a bandit village whose start is in the chunk holding this point. Its layout follows from the
// world seed and the chunk, so every take meets the same village: towers with archers on their roofs, husks in its
// lanes, a score of loot chests and barrels and four hoglin-rider spawners in its heart.
// A second village west of it, its lanes ending where the open ground begins, makes a town of the two.
const WEST = { id: "dungeons_arise:bandit_village", x: -80, z: 112 };
const DUNGEON = { id: "dungeons_arise:bandit_village", x: 16, z: 96 };
// The heart of the village the squad loots, picked from above by two opposite corners: the low corner on the ground
// at its south-west edge, the high one on the roof of the house beyond the north-east tower, so the box reaches from
// the cellars up through the tower's spawner room but stops below its top, where the archers stand and the only way
// down is long enough to strand a squad that ends its order there. It holds the village's four central spawners and
// most of its containers.
const LOW_CORNER = { x: -1, z: 105 };
const HIGH_CORNER = { x: 57, z: 71 };
// Where the hull stands to shell each village: the gun looks east from its nose and reaches some seventy blocks.
const EAST_STATION = { x: -30, z: 96 };
// Where the husks bar the way from the drop to the first houses.
const HUSKS = { x: 7, z: 93 };
const SALVO = 7;
// How near and how far of the gun a shell comes down where it is aimed, from this height.
const REACH = [38, 72];
// The pods come down on the open ground between the two villages, where the helm's menu, right of the bow, leaves the
// ground below the drop free to be clicked.
const DROP_ZONE = { x: -22, z: 88 };
// Where the commander stands on the ground while the squad fights, out of the picture and away from the spawners.
const STAND_AT = { x: -26, z: 58 };
// High enough to clear the village's tallest tower when the hull stands over it, low enough for the winch and pods.
// This is the hull's centre of mass, which the envelope lifts well above the gondola floor.
const CRUISE = 123;
// Where each station stands relative to the hull's pose, measured on the level hull.
const GUN = { x: 17.6, z: 1.9 };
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
      look: { options: FILM_LOOK },
    });
    const { server, client } = pair;
    const player = (await waitForGroundedPlayer(server)).name;
    const command = (line: string) => world.command(server, line);
    // The raid is one unbroken shot. While it rolls the world runs live and is only waited for; before, it stands still
    // and is moved on by hand. What each stretch of the shot shows is marked, for the cut to set its pace by.
    let rolling = 0;
    const marks: { name: string; from: number; to: number }[] = [];
    const elapsed = () => (Date.now() - rolling) / 1000;
    const advance = async (ticks: number) => { if (rolling) await sleepMs(ticks * 50); else await tick.sprint(server, ticks); };
    const click = (at: { x: number; y: number }, button: "left" | "right" = "left") =>
      input.click(client, { x: at.x, y: at.y }, { button });
    const project = (at: Vec) => client.run(PROJECT_POINT, { at });
    const inside = (p: { x: number; y: number }, margin = 24) =>
      p.x > margin && p.x < GUI.width - margin && p.y > margin && p.y < GUI.height - margin;

    await tryCommand(server, "op " + player);
    await cinematicWorld(server);
    await command("difficulty easy");
    await command("gamerule showDeathMessages false");
    await command("time set 6000");
    await command("gamemode creative " + player);
    await command("forceload add -208 0 95 175");
    await command(`tp ${player} -90 140 60`);
    await advance(10);
    await safeAction(() => screen.dismiss(client));
    await camera.fov(client, 58);

    // The village, set down before anything else, and given a moment for Lootr to take over its loot chests.
    const west = await server.run(PLACE, WEST);
    const village = await server.run(PLACE, DUNGEON);
    await advance(40);
    run.note("village", village);
    run.note("west", west);
    const ground = (...at: number[][]) => server.run(GROUND, { at });
    const census = (box: Box): Promise<Census> => server.run(CENSUS, { ...box, player });
    {
      const whole = await census(village);
      run.note("village-census", whole);
      if (!whole.lootr || whole.spawners.length < 4) throw new Error(`Not the village the take expects: ${JSON.stringify(whole)}`);
    }
    // The loot box, from the blocks the two clicks will land on.
    let low = { x: LOW_CORNER.x, y: await ground([LOW_CORNER.x, LOW_CORNER.z]) - 1, z: LOW_CORNER.z };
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
    const clearTowers = async () => {
      for (const kind of Object.keys((await census(village)).hostiles)) {
        const [x, y, z] = village.min;
        await command(`kill @e[type=${kind},x=${x},y=${y},z=${z},dx=${village.max[0] - x},dy=${village.max[1] - y},dz=${village.max[2] - z}]`)
          .catch(() => undefined);
      }
    };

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
    run.note("fitted", await server.run(FACILITIES, { colony: colony_id }));
    // Every tube carries a crew pod: the raid needs no supplies.
    run.note("stock", await stockRooms(server, colony_id, structure,
      { shot: "createbigcannons:he_shell", count: 13, supply: false }));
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
    // Off camera the view may stand anywhere; filmed, it only pans and zooms at the map's angle.
    const view = async (to: View) => {
      await client.run(UNLENS);
      return client.run(SORTIE_VIEW, to);
    };
    let held: Lens | undefined;
    const lens = async (to: Lens, seconds?: number) => {
      const same = held && Math.hypot(held.focus.x - to.focus.x, held.focus.z - to.focus.z) < .5 && Math.abs(held.span - to.span) < .5;
      if (rolling && same) return;
      held = to;
      // On camera the view never jumps.
      await client.run(LENS, { ...to, seconds: seconds ?? (rolling ? 2 : undefined) });
      if (rolling && seconds === undefined) await sleepMs(2100);
    };
    // The nearest column to a target whose top a click at the pointer would really land on.
    const pickNear = async (at: { x: number; z: number }, reach = 6, ceiling = Infinity) => {
      const cells: number[][] = [];
      for (let dx = -reach; dx <= reach; dx++) for (let dz = -reach; dz <= reach; dz++) {
        cells.push([Math.floor(at.x) + dx, Math.floor(at.z) + dz]);
      }
      cells.sort((a, b) => Math.hypot(a[0] + .5 - at.x, a[1] + .5 - at.z) - Math.hypot(b[0] + .5 - at.x, b[1] + .5 - at.z));
      const tops = await server.run(GROUNDS, { at: cells });
      for (const [i, [x, z]] of cells.entries()) {
        const y = tops[i];
        if (y === null || y > ceiling) continue;
        const goal = { x: x + .5, y, z: z + .5 };
        const spot = await project(goal);
        if (inside(spot) && await client.run(CLEAR_PICK, { x: spot.x, y: spot.y, goal })) return { goal, spot };
      }
      return undefined;
    };
    // One stretch of the shot. Everything between two of them is marked too, by what is left over.
    const clip = async (name: string, _subject: string, _seconds: number, during: () => Promise<unknown>) => {
      const from = elapsed();
      await during();
      marks.push({ name, from, to: elapsed() });
      run.note("marks", marks);
    };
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
        // Done, but the session it opens is only just starting.
        if (state.orderName === name && state.orderEnd === "done" && i < 15) continue;
        throw new Error(`${leg}: helm rejected ${name}: ${JSON.stringify(state)}`);
      }
      return false;
    };
    const selectHull = async () => {
      await closeMenus();
      if (await offered("folkways.card.button.hold")) return;
      const at = await pose();
      // Wherever along the envelope the view shows it.
      for (const dx of [0, 28, -28, 36, -36]) {
        const spot = await project({ x: at.x + dx, y: at.y + 6, z: at.z });
        if (!inside(spot, 12)) continue;
        await click(spot);
        break;
      }
      await rest();
      await sleepMs(500);
      await expect.poll(() => offered("folkways.card.button.hold")).toBe(true);
    };
    type Destination = { x: number; z: number };
    // An order given on camera, the view held at its one angle: select the hull, right-click the ground. Answers where the
    // ship was sent, the clickable ground nearest the target. The view may pan on after the ship.
    const filmedOrder = async (leg: string, target: Destination,
      shot: { name: string; subject: string; seconds: number; to?: Lens }) => {
      const picked = await pickNear(target, 14);
      if (!picked) throw new Error(`${leg}: no clear ground pick near ${JSON.stringify(target)}`);
      run.note(leg + "-click", { target, picked });
      await clip(shot.name, shot.subject, shot.seconds, async () => {
        const end = Date.now() + shot.seconds * 1000 - 300;
        await sleepMs(500);
        // A squad still selected would take the right-click for itself.
        if (await offered("folkways.rts.unit.move")) await click({ x: GUI.width * .3, y: GUI.height * .72 });
        await selectHull();
        const previous = (await helm()).orderTick;
        await input.move(client, picked.spot);
        await sleepMs(300);
        const cover = (await client.run(MENUS)).find(menu => picked.spot.x > menu.left - 2 && picked.spot.x < menu.right + 2
          && picked.spot.y > menu.top - 2 && picked.spot.y < menu.bottom + 2);
        if (cover) throw new Error(`${leg}: the menu ${JSON.stringify(cover)} stands over ${JSON.stringify(picked)}`);
        await click(picked.spot, "right");
        if (!await awaitOrder(leg, "fly", previous, true)) throw new Error(`${leg}: the helm received no order`);
        // The menu has served, and would stand over the flight.
        await sleepMs(700);
        await closeMenus();
        if (shot.to) await lens(shot.to, shot.seconds - 4.5);
        await sleepMs(Math.max(0, end - Date.now()));
      });
      return { x: picked.goal.x, z: picked.goal.z };
    };
    const helmOrder = async (leg: string, target: Destination, shot?: { name: string; subject: string; seconds: number; to?: Lens }): Promise<Destination> => {
      if (shot || rolling) return filmedOrder(leg, target, shot ?? { name: leg, subject: leg, seconds: 3 });
      const at = await pose();
      const floor = await ground([target.x, target.z]);
      const goal = { x: Math.floor(target.x) + .5, y: floor, z: Math.floor(target.z) + .5 };
      const panorama = shipView(at, 112);
      await view(panorama);
      await frames(client, 6);
      // A facility menu leaves the current squad selected. Clear it so right-click targets the helm.
      if (await offered("folkways.rts.unit.move")) await input.key(client, { keyCode: ESCAPE });
      await selectHull();
      await advance(5);
      const previous = (await helm()).orderTick;
      // Reframe from the other side if the card or a tool covers the destination.
      for (const offset of [0, 180, 90, -90]) {
        await view({ focus: goal, yaw: panorama.yaw + offset, pitch: 80, distance: 65 });
        await frames(client, 6);
        // The nearest column that can be picked: straight below may be water or a tree.
        const picked = await pickNear(goal, 24);
        if (!picked) continue;
        const { spot } = picked;
        await input.move(client, spot);
        await sleepMs(250);
        if (!await client.run(CLEAR_PICK, { x: spot.x, y: spot.y, goal: picked.goal })) continue;
        run.note(leg + "-click", { at, target, spot });
        await click(spot, "right");
        // Scenery or a passing entity can intercept a ground pick. Try another view only
        // when the helm received nothing. A rejected order always fails the take.
        if (await awaitOrder(leg, "fly", previous, false)) return { x: picked.goal.x, z: picked.goal.z };
      }
      throw new Error(`${leg}: no clear ground pick for ${JSON.stringify(goal)}`);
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

    // The view from above in the control mode, with the marks over the colony's things, as the shot opens.
    await camera.hud(client, false);
    await openOverheadMapped(server, client, 20);
    await pickRtsTool(client);
    await client.run(LABELS, { shown: true });
    await client.run(GUI_SCALE, { scale: 3 });
    await client.run(QUIET_TOASTS);
    await frames(client, 20);
    const ship = await shipPose(server, structure);
    // Three framings at the map's angle: the west village under the guns, the east one, and the ground the squad fights over.
    const { pitch } = await client.run(LENS, { focus: { x: ship.x, y: 80, z: ship.z }, span: 200 });
    run.note("map-pitch", pitch);
    const over = (at: Vec) => fitLens([...hullBox(at), { x: -35, y: 70, z: 62 }, { x: -110, y: 66, z: 142 }], pitch);
    let townWest = over(ship);
    const townEast = { ...fitLens([...hullBox({ ...EAST_STATION, y: CRUISE }), { x: 66, y: 75, z: 60 }, { x: 40, y: 72, z: 122 }], pitch),
      span: townWest.span };
    const field = fitLens([{ x: DROP_ZONE.x - 2, y: 70, z: DROP_ZONE.z + 4 }, ...(await heartPoints()), { x: 50, y: 121, z: 92 }],
      pitch, { left: .06, right: .74, top: .06, bottom: .94 });
    run.note("lenses", { townWest, townEast, field });
    await lens(townWest);
    await rest();
    await frames(client, 20);

    // Bring the drives online at the mooring. Cast off only once the gas supports the hull.
    await selectHull();
    const beforeHold = await helm();
    await press("folkways.card.button.hold");
    // The order waits, its button greyed, for the pilot to reach the helm; a click that missed leaves it to be pressed.
    let holding = false;
    for (let i = 0; i < 20 && !holding; i++) {
      holding = await awaitOrder("launch", "hold", beforeHold.orderTick, false);
      if (holding) break;
      const button = (await panelElements(client)).find(el => el.id === "folkways.card.button.hold");
      if (!button) await selectHull();
      else if (button.active) await press("folkways.card.button.hold");
    }
    expect(holding).toBe(true);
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
    // The mooring lies over water, where no order can send the ship back to: the shot opens from the shore beside it.
    const shore = await arrive("shore", await helmOrder("shore", ship));
    townWest = over(shore);
    await lens(townWest);
    await advance(10);

    // 01 The guns: the deck's mark opens its menu, and house after house is aimed at and fired on, first in the west
    // village, then, the helm having brought the ship on, in the east one.
    const houses = [west, village].map(one => one.pieces.filter(piece => /_(house|deco)_/.test(piece)).map(piece => {
      const [a, b] = piece.split(" ")[1].split("..").map(corner => corner.split(",").map(Number));
      return { x: (a[0] + b[0]) / 2 + .5, z: (a[2] + b[2]) / 2 + .5 };
    }));
    const spawnersAt = (await census(village)).spawners;
    type Pick = NonNullable<Awaited<ReturnType<typeof pickNear>>>;
    const idle = async (limit: number) => {
      const end = Date.now() + limit;
      while (Date.now() < end) {
        const gunNow = await read("gun_deck", 0, "fire");
        if (gunNow.busy === "Bool[on=false]" && gunNow.running === "[]") return gunNow;
        if (rolling) await sleepMs(120);
        else await advance(5);
      }
      return undefined;
    };
    const aimAt = async (spot: { x: number; y: number }) => {
      await clickElement(client, { id: "folkways.card.target.aim" });
      await sleepMs(250);
      await click(spot);
      await sleepMs(250);
      const aimed = await idle(12000);
      // The card hears of it within half a second, and its buttons come back.
      if (!rolling) await advance(12);
      return { laid: aimed?.ending === "done", point: aimed?.aim?.match(/-?\d+(\.\d+)?/g)?.map(Number) ?? [] };
    };
    // Rehearsed before the shot: the gun is laid on each house once, so the barrage calls only those it bears on.
    const rehearse = async (name: string, among: { x: number; z: number }[], station: Vec): Promise<Pick[]> => {
      const gun = { x: station.x + GUN.x, z: station.z + GUN.z };
      // Within the gun's reach and the arc its opening leaves, well apart from one another, and clear of the spawners.
      const targets: { x: number; z: number }[] = [];
      for (const house of [...among].sort((a, b) => a.x - b.x)) {
        const ahead = house.x - gun.x, aside = Math.abs(house.z - gun.z);
        if (ahead < REACH[0] || Math.hypot(ahead, aside) > REACH[1] || aside > ahead * .55) continue;
        if (targets.some(t => Math.hypot(t.x - house.x, t.z - house.z) < 8)) continue;
        if (spawnersAt.some(at => Math.hypot(at[0] - house.x, at[2] - house.z) < 6)) continue;
        targets.push(house);
      }
      // Spread over the whole reach, never one next to the last: every other one first, then those between.
      targets.push(...targets.splice(0).map((t, i) => ({ t, turn: i % 2 })).sort((a, b) => a.turn - b.turn).map(one => one.t));
      const picks = [];
      for (const target of targets) {
        const picked = await pickNear(target, 3);
        if (picked) picks.push(picked);
      }
      run.note(name + "-targets", { targets, picks });
      if (picks.length < 3) throw new Error(`${name}: only ${picks.length} houses under the gun`);
      await selectStation("gun_deck", 0, "folkways.card.target.aim");
      const borne: Pick[] = [];
      for (const pick of picks) {
        const { laid, point } = await aimAt(pick.spot);
        if (laid && Math.hypot(point[0] - pick.goal.x, point[2] - pick.goal.z) <= 3) borne.push(pick);
      }
      run.note(name + "-borne", borne);
      if (borne.length < 3) throw new Error(`${name}: the gun bears on only ${borne.length} houses`);
      await closeMenus();
      return borne;
    };
    const shell = async (name: string, borne: Pick[]) => {
      const shots: unknown[] = [];
      await clip(name, "Aim at one house after another and fire, from the gun deck's menu", 36, async () => {
        run.note(name + "-select", await selectStation("gun_deck", 0, "folkways.card.target.aim"));
        await sleepMs(400);
        for (const { goal } of borne.slice(0, SALVO)) {
          const picked = await pickNear(goal, 2);
          if (!picked) continue;
          const { laid, point } = await aimAt(picked.spot);
          if (!laid || Math.hypot(point[0] - goal.x, point[2] - goal.z) > 5) { shots.push({ goal, missed: point }); continue; }
          await press("folkways.card.button.fire");
          await sleepMs(150);
          shots.push({ goal, ammo: (await idle(12000))?.ammo });
        }
        // The last shell comes down, and its smoke thins.
        await sleepMs(3500);
      });
      run.note(name + "-shots", shots);
      if (shots.filter(one => (one as { ammo?: string }).ammo).length < 3) throw new Error(`${name}: the guns hardly fired: ${JSON.stringify(shots)}`);
      await closeMenus();
    };
    const westHouses = await rehearse("shell-west", houses[0], shore);
    const eastAt = await arrive("rehearse-east", await helmOrder("rehearse-east", EAST_STATION));
    await lens(townEast);
    await advance(10);
    const eastHouses = await rehearse("shell-east", houses[1], eastAt);
    // Husks, the village's own kind, stand ready before the shot: on the open ground between the drop and the first
    // houses, and in the lanes behind. They sleep, and nothing harms them, until the squad is sent at them.
    await lens(field);
    await advance(5);
    const posts: number[][] = [];
    for (let x = 2; x <= 13 && posts.length < 9; x += 4) for (let z = DROP_ZONE.z - 3; z <= DROP_ZONE.z + 13; z += 5) {
      const at = await pickNear({ x: x + (z % 2), z }, 1);
      if (at && at.goal.y <= low.y + 4 && posts.length < 9) posts.push([Math.floor(at.goal.x), Math.floor(at.goal.z), 10]);
    }
    if (posts.length < 6) throw new Error(`Only ${posts.length} husks found open ground`);
    // An open lane in the heart, where a click finds the ground rather than a roof, behind the husks that hold
    // the way in.
    const lane = await (async () => {
      const cells: number[][] = [];
      for (let x = area.minX; x <= area.maxX; x++) for (let z = area.minZ; z <= area.maxZ; z++) cells.push([x, z]);
      const heights = await server.run(GROUNDS, { at: cells });
      const top = new Map(cells.map((c, i) => [c.join(), heights[i]]));
      const foes = (await census(village)).hostileAt.filter(at => at[1] <= low.y + 8 && insideSite(at[0], at[2], 8));
      const aim = { x: 38, z: 102 };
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
    const ahead: number[][] = [];
    for (const [dx, dz] of [[-5, -3], [-3, 4], [2, -5], [4, 3], [6, -1], [0, 7], [-8, 1], [8, 5]]) {
      const at = await pickNear({ x: lane.x + dx, z: lane.z + dz }, 1);
      if (at && at.goal.y <= low.y + 6 && ahead.length < 6) ahead.push([Math.floor(at.goal.x), Math.floor(at.goal.z), 10]);
    }
    run.note("husks", { posts, ahead });
    if (ahead.length < 3) throw new Error(`Only ${ahead.length} husks found open ground in the lanes`);
    const huskIds = await server.run(FOES, { at: posts, face: [DROP_ZONE.x, DROP_ZONE.z] });
    const aheadIds = await server.run(FOES, { at: ahead, face: [HUSKS.x, HUSKS.z] });
    await server.run(SHELTER, { foes: [...huskIds, ...aheadIds] });
    await arrive("rehearse-west", await helmOrder("rehearse-west", shore));
    await closeMenus();
    run.note("facilities", await server.run(FACILITIES, { colony: colony_id }));
    await lens({ focus: townWest.focus, span: 200 });
    await rest();
    await frames(client, 40);
    // The last refusal, if any, leaves the corner of the picture.
    await sleepMs(4500);

    const raid = async () => {
    rolling = Date.now();
    await clip("map", "Diorama's map, the zeppelin on it, zooms straight down onto the town", 10, async () => {
      await sleepMs(1200);
      await lens(townWest, 7);
      await sleepMs(7400);
    });
    run.note("hostiles-before-strike", (await census(village)).hostiles);
    await shell("shell-west", westHouses);
    const station = await helmOrder("helm", EAST_STATION, { name: "helm", seconds: 24, to: townEast,
      subject: "Select the zeppelin, right-click east of it: the helm takes it on over the town" });
    const east = await arrive("helm", station);
    await lens(townEast);
    await advance(10);
    await shell("shell-east", eastHouses);
    run.note("hostiles-after-strike", (await census(village)).hostiles);
    run.note("heart-after-strike", await census(await heartBox()));

    // 04 The squad: a box round the pod bay picks the riders, and their card offers Launch.
    {
      const middle = (TUBES[1] + TUBES[2]) / 2;
      const launch = { x: DROP_ZONE.x - middle, z: DROP_ZONE.z - TUBE_Z };
      await arrive("drop", await helmOrder("drop", launch));
      await closeMenus();
      run.note("reseat", await seat(false));
      run.note("pods", await server.run(PODS, { colony: colony_id, structure }));
      const at = await pose();
      const bay = TUBES.map(x => ({ x: at.x + x, y: at.y + DECK.y + 1.5, z: at.z + TUBE_Z }));
      await lens(townEast);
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
      run.note("realms", await server.run(REALMS, { player, colony: colony_id }));
      const drops = await Promise.all(TUBES.map((_, i) => landing(i)));
      run.note("landings", drops);
      // Put the pick away, so the shot shows it made.
      await click({ x: 40, y: 300 });
      await lens(townEast);
      await advance(5);
      await clip("launch", "Box the riders in the pod bay; their squad card offers Launch, and the pods drop", 10, async () => {
        await sleepMs(700);
        run.note("launch-drag", await dragAround(bay, 20));
        await sleepMs(1200);
        if (!(await offered("folkways.rts.unit.launch"))) {
          run.note("launch-pick-fallback", true);
          await client.run(PICK, { residents: squad.riders });
        }
        await press("folkways.rts.unit.launch");
        await lens(field, 4);
        await sleepMs(6800);
      });
      run.note("landed", await people_());
      // The view orders only units in the commander's own realm: aboard, the riders; on the ground, the squad. The
      // commander's body steps down to the plain north-west of the village, out of the picture, to command it there.
      await standOnPlain();
      run.note("grounded", await server.run(REALMS, { player, colony: colony_id }));
    }

    // 05 Attack: the squad, out of its pods, attack-moves into the east village's heart. The view stays where the drop
    // left it until the squad is back aboard.
    const standOff = { x: DROP_ZONE.x - 45, z: site.z };
    {
      await closeMenus();
      const people = await people_();
      await lens(field);
      // At the husks first: a squad on the attack takes on only what stands within a dozen blocks of where it is sent.
      const mark = await pickNear(HUSKS, 4);
      const next = await pickNear(lane, 4);
      if (!mark || !next) throw new Error("No clear ground for the attack order");
      // Drawn a little nearer over each fight and back again, at the same angle; the fight left of the squad's card.
      const nearer = (at: { x: number; z: number }): Lens => ({ focus: { x: at.x + 9, y: low.y, z: at.z }, span: field.span * .68 });
      // The whole squad has to come home for the shots after.
      for (const id of squadIds) await command(`effect give ${id} minecraft:resistance infinite 1 true`);
      const foes = (ids: string[]) => server.run(FOES_LEFT, { foes: ids });
      // Seen through off camera if it has to be; those that strayed out of the squad's reach are taken away.
      const mopUp = async (name: string, ids: string[]) => {
        const standing = await foes(ids);
        run.note(name, standing);
        if (ids.length - standing < 3) throw new Error(`${name}: ${standing} of ${ids.length} husks standing`);
        if (standing) await server.run(DISMISS, { foes: ids });
        const people = await people_();
        run.note(name + "-squad", people);
        if (people.length !== SQUAD_SIZE) throw new Error(`${name}: only ${people.length} of the squad live`);
      };
      const fought = async (ids: string[]) => { for (let i = 0; i < 40 && await foes(ids); i++) await sleepMs(500); };
      await advance(5);
      const awake = await server.run(WAKE, { at: squadIds, foes: huskIds });
      run.note("woken", awake);
      await clip("attack", "Attack with the squad's card, at the husks before the village", 17, async () => {
        await sleepMs(800);
        if (!(await offered("folkways.rts.unit.attack"))) {
          await dragAround(people.map(p => ({ x: p.x, y: p.y + 1, z: p.z })));
          await sleepMs(700);
        }
        await press("folkways.rts.unit.attack");
        await sleepMs(500);
        await click(mark.spot);
        await sleepMs(1200);
        // Ctrl+1 lets the commander recall this squad after selecting a station.
        await input.key(client, { keyCode: KEY_1, modifiers: ["ctrl"] });
        await rest();
        await lens(nearer({ x: HUSKS.x - 5, z: HUSKS.z }), 3);
        await sleepMs(3000);
        await fought(huskIds);
        await sleepMs(800);
        await lens(field, 2.5);
        await sleepMs(2700);
      });
      await mopUp("husks-left", huskIds);
      await server.run(WAKE, { at: squadIds, foes: aheadIds });
      await clip("fight", "Attack again, into the village", 15, async () => {
        await sleepMs(500);
        await press("folkways.rts.unit.attack");
        await sleepMs(400);
        await click(next.spot);
        await rest();
        await lens(nearer({ x: lane.x - 7, z: lane.z }), 3.5);
        await sleepMs(3500);
        await fought(aheadIds);
        await sleepMs(800);
        await lens(field, 2.5);
        await sleepMs(2700);
      });
      await mopUp("ahead-left", aheadIds);
      // Those shut up in the towers would have the looters break off again and again for foes they cannot reach.
      const left = (await census(village)).hostiles;
      await clearTowers();
      run.note("hostiles-after-fight", left);
      run.note("after-fight", await people_());
      run.note("units-after-fight", await client.run(UNITS));
      // The hull stands off west while the squad works, its shadow clear of the village.
      await lens(townEast);
      run.note("clear", await arrive("stand-off", await helmOrder("stand-off", standOff)));
      await closeMenus();
      await lens(field);
    }

    // 06 Loot area: the squad recalled from its card, Loot area, then the two corners of the village's heart.
    await lens(field);
    await advance(5);
    // A palm may stand between the view and the planned corner: take the nearest open ground a click really lands on.
    const corner = await pickNear({ x: low.x + .5, z: low.z + .5 }, 9, low.y + 3);
    if (!corner) throw new Error(`No open ground to click near the low corner ${JSON.stringify(low)}`);
    low = { x: Math.floor(corner.goal.x), y: corner.goal.y - 1, z: Math.floor(corner.goal.z) };
    const heart = await heartBox();
    // Counted a little beyond the planned box: a corner's click may land a block off, and the count is cut down to the
    // box the order really covers once it is given.
    const counted = await census({ min: heart.min.map(v => v - 3), max: heart.max.map(v => v + 3) });
    const packsBefore = await packs();
    run.note("loot-box", heart);
    let ordered: number[] = [];
    {
      const high = await highTop();
      await clip("loot", "Select the squad, Loot area, and click the heart's low and high corners", 8, async () => {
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
      while (looted < 6000 && !(await done())) {
        if (looted % 1000 < 40) await clearTowers();
        await advance(40);
        looted += 40;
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
      // A stop the squad cannot reach (a chest up a ladder-only tower, say) can hold the order open; the order to
      // assemble takes over from it.
      run.note("loot-done", await done());
      if (before.spawners.length === 0 || after.spawners.length !== 0) throw new Error(`Spawners left standing: ${JSON.stringify(result)}`);
    }

    let haul = field;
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
        const height = heights[index];
        if (height === null || height > low.y + 5) return false;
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
      // Only ground a click reaches in the held view.
      await lens(field);
      const reachable: number[] = [];
      for (const i of patches.slice(0, 160)) {
        if (reachable.length === 12) break;
        const goal = { x: cells[i][0] + .5, y: heights[i], z: cells[i][1] + .5 };
        const spot = await project(goal);
        if (inside(spot) && await client.run(CLEAR_PICK, { x: spot.x, y: spot.y, goal })) reachable.push(i);
      }
      patches.splice(0, patches.length, ...reachable);
      const sites = patches.map(i => [cells[i][0], heights[i], cells[i][1]]);
      const patch = patches[await server.run(LANDING, { ids: squadIds, sites })];
      if (patch === undefined) throw new Error("No reachable level landing site near the squad");
      const drop = { x: cells[patch][0] + .5, z: cells[patch][1] + .5 };
      run.note("drop", drop);
      const over = { x: drop.x - BASKET.x, z: drop.z - BASKET.z };
      const floor = await ground([drop.x, drop.z]);
      // Place the ground order before the hull and basket cover the pickup point.
      const rendezvous = { ...drop, y: floor };
      // Drawn back over the assembling squad until the whole hull fits above them, and its nose where it stands off west.
      haul = fitLens([...hullBox({ ...over, y: CRUISE }), { x: standOff.x + 24, y: CRUISE, z: standOff.z },
        { x: drop.x, y: floor, z: drop.z + 6 }], pitch, { left: .04, right: .96, top: .08, bottom: .8 });
      run.note("haul", haul);
      const assemble = async () => {
        await closeMenus();
        await recall();
        await sleepMs(500);
        await press("folkways.rts.unit.move");
        await sleepMs(300);
        const picked = await pickNear(rendezvous, 1);
        if (!picked) throw new Error(`No clear ground pick for the extraction order at ${JSON.stringify(rendezvous)}`);
        await click(picked.spot);
        await rest();
      };
      await clip("board", "Recall the squad and assemble at the landing site", 9, async () => {
        await sleepMs(1300);
        await assemble();
        await sleepMs(3300);
        await lens(haul, 3.2);
        await sleepMs(3500);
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
      const gathered = await people_();
      run.note("rendezvous", gathered);
      if (gathered.length !== SQUAD_SIZE || gathered.some(p => Math.hypot(p.x - drop.x, p.z - drop.z) > 5.5)) {
        throw new Error(`Not all of the squad reached the landing site: ${JSON.stringify(gathered)}`);
      }
      await click({ x: GUI.width * .3, y: GUI.height * .72 });
      const near = await helmOrder("return", over, { name: "return", subject: "A helm order brings the winch over the squad", seconds: 16 });
      await arrive("return", near);
      // The last blocks off camera: the basket must come down on the squad's own patch.
      if (Math.hypot(near.x - over.x, near.z - over.z) > .8) {
        await helmOrder("return-trim", over);
        await arrive("return-trim", over);
      }
      run.note("over-squad", await pose());
      await closeMenus();
      await lens(haul);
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
      await closeMenus();
      await click({ x: GUI.width * .3, y: GUI.height * .72 });
      await lens(haul);
      await advance(5);
      await clip("end", "The view draws back over the shelled town and the zeppelin", 9, async () => {
        await lens({ focus: { ...townEast.focus, x: townEast.focus.x + 20 }, span: townEast.span }, 6);
        await sleepMs(8600);
      });
    }
    };
    await promoClip(run, client, server, "raid", { subject: "The whole raid, from the map to the zeppelin over the looted town, in one unbroken shot",
      seconds: 1, during: raid });
    rolling = 0;
    run.note("facilities-after", await server.run(FACILITIES, { colony: colony_id }));
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(info);
  }
});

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
import { HELM_WATCH, inspectHelm, stageHelm } from "./sky-helm";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { seatSquad, stageRooms, stations, stockRooms } from "./sky-rooms";
import { FLIGHT, stageDeckHands } from "./sky-ship";
import { BOUNDS, SORTIE_SCENE as SCENE } from "./sky-zeppelin";
import { COMMAND, GROUND, GROUNDS, GUI_SCALE, SEAT, PICK, PODS, READ, REALMS, SQUAD_STATE, STEER, RIDERS, CRATES, HOARD, STAND, UNITS, VIEW_GLIDE, GROUP_DIAG, fitView, hullBox, type View } from "./sky-sortie";

// The sortie's body, all of it from the player's own view from above: Diorama's map of the region zooms down onto the
// zeppelin, and from there every order goes through the view's own cards and clicks. The helm takes the ship to the
// site, the gun deck and the bomb bay strike it, the squad drops in its pods, attacks, packs the loot and
// is wound back aboard by the rescue winch. The cold open is sortie-section.take.ts.

const ORIGIN = { x: -40, y: 128, z: 40 };
// Open plains south of the lake, a short flight from the settlement.
const SITE = { x: 0, z: 96 };
// Low enough for the winch and the pods, high enough for the gun to reach down at the site. This is the hull's centre of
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
// The view's usual angle: looking north, so the site to the east of the ship reads left to right.
const YAW = 180;
const PITCH = 54;
// The GUI at scale 3 on the 1920 by 1080 window: the cards stay readable in the film.
const GUI = { width: 640, height: 360 };
// GLFW's 1 key: the first group card.
const KEY_1 = 49;

type Vec = { x: number; y: number; z: number };

test("the airship raids a ground target, every order given from the view from above", async ({}, info) => {
  test.setTimeout(Math.max(info.timeout, 90 * 60_000));
  const run = take("sortie");
  let pair: PromoPair | undefined;
  try {
    pair = await launchPromoPair("sortie", {
      config: "blockwright.toml#promo-sortie",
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
    await advance(15);
    run.note("drives", await stageHelm(server, colony_id, ORIGIN, structure));
    run.note("rooms", await stageRooms(server, colony_id, ORIGIN, structure));
    // The last tube carries the supply pod: rations for the squad.
    run.note("stock", await stockRooms(server, colony_id, structure, { shot: "createbigcannons:he_shell", count: 3 }));
    await advance(60);
    run.note("pods-stocked", await server.run(PODS, { colony: colony_id, structure }));
    for (let i = 0; i < 4; i++) run.note(`tube-${i}`, await server.run(READ, { colony: colony_id, structure, label: "drop_pod_launcher", index: i, part: "fire" }));
    const squad = await seatSquad(server, colony_id, structure, player, 3) as { squad: string; riders: string[] };
    const squadIds = squad.riders;
    run.note("squad", squad);
    const rooms = await stations(server, colony_id, structure);
    run.note("stations", rooms);

    const steer = (to: { x?: number; z?: number; helm?: boolean; height?: number }) =>
      server.run(STEER, { structure, ...to });
    const pose = () => steer({});
    const read = (label: string, index: number, part: string) =>
      server.run(READ, { colony: colony_id, structure, label, index, part });
    const members = () => server.run(SQUAD_STATE, { colony: colony_id });
    // The squad's people as they stand, by id: a squad member is in it however its group reads.
    const people_ = async () => (await server.run(RIDERS, { colony: colony_id, ids: squadIds })).filter(p => p.alive);
    const ground = (...at: number[][]) => server.run(GROUND, { at });
    const helm = () => inspectHelm(server, colony_id, structure);
    // Eases the hull to a station with the helm off; only for small corrections the helm leaves.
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
    // The hull comes down from where it was assembled to its cruising height before the film starts.
    {
      const at = await pose();
      run.note("cruise", await moveTo(at.x, at.z));
    }
    const view = (to: View, seconds = 0) => client.run(VIEW_GLIDE, { ...to, seconds });
    const clip = (name: string, subject: string, seconds: number, during: () => Promise<unknown>) =>
      promoClip(run, client, server, name, { subject, seconds, during });
    const elements = async () => (await panelElements(client)).map(el => el.id).filter(Boolean) as string[];
    const offered = async (id: string) => (await elements()).includes(id);
    // A card button pressed, then the pointer taken off it so its tooltip does not stay over the picture.
    const press = async (id: string) => {
      await clickElement(client, { id });
      await input.move(client, { x: GUI.width - 6, y: GUI.height / 2 });
    };
    // TODO(sortie target) Replace the open plain with a defended site and stocked containers.
    const { x, z } = SITE;
    const y = await ground([x, z]);
    const area = { x, z, minX: x - 12, maxX: x + 12, minZ: z - 12, maxZ: z + 12 };
    const insideSite = (x: number, z: number, margin: number) =>
      x >= area.minX - margin && x <= area.maxX + margin && z >= area.minZ - margin && z <= area.maxZ + margin;
    const east = { x: x + 8, y, z };
    const west = { x: x - 8, y, z };

    // A station inside the hull is picked with a small box dragged round where it stands: a box takes the facility
    // whose outline it covers most. Where that does not bring up its card, the card is brought up as the book's "show"
    // does, and the take says so.
    const selectStation = async (label: string, index: number, expectId: string) => {
      // Stations west to east, as the take's other station tasks count them.
      const station = [...(await stations(server, colony_id, structure))[label]].sort((a, b) => a.local[0] - b.local[0])[index];
      const at = await project({ x: station.world[0], y: station.world[1], z: station.world[2] });
      for (const pad of [7, 11]) {
        await input.drag(client, { from: { x: at.x - pad, y: at.y - pad }, to: { x: at.x + pad, y: at.y + pad }, steps: 10 });
        await sleepMs(700);
        if (await offered(expectId)) return "boxed";
      }
      await client.run(COMMAND, { facility: station.facility });
      await sleepMs(500);
      run.note(`select-${label}-${index}`, { fallback: true, offered: await offered(expectId), at });
      return "shown";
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
    // The helm order: select the hull, then right-click where it should fly; true once the helm takes it.
    const helmOrder = async (target: { x: number; z: number }) => {
      // Hand the hull's horizontal motion to the helm; the take only holds its height and trim.
      await steer({ helm: true, height: CRUISE });
      const at = await pose();
      await click(await project({ x: at.x, y: at.y + 6, z: at.z }));
      // Off the hull's reading card, so its tooltip does not stand over the order.
      await input.move(client, { x: GUI.width - 6, y: GUI.height / 2 });
      await sleepMs(900);
      // Pan out over both the whole hull and where it should go.
      const floor = await ground([target.x, target.z]);
      await view(orderView(at, { x: target.x, y: floor, z: target.z }), 1.3);
      await sleepMs(1500);
      const spot = await project({ x: target.x, y: floor, z: target.z });
      run.note("helm-click", { spot, inside: inside(spot) });
      await input.move(client, spot);
      await sleepMs(250);
      await click(spot, "right");
      for (let i = 0; i < 20 && !(await helm()).operating; i++) await sleepMs(200);
      return helm();
    };
    // The pilot takes the helm's seat before an order: the post lets an idle pilot go.
    const staff = async () => {
      await tick.freeze(server, false);
      for (let i = 0; i < 60 && (await helm()).staffed !== 1; i++) await sleepMs(500);
      await tick.freeze(server, true);
      return (await helm()).staffed;
    };
    // Runs the world on until the hull stands over the target, then hands any small remainder to the station keeper.
    const arrive = async (target: { x: number; z: number }) => {
      for (let i = 0; i < 60; i++) {
        const at = await pose();
        if (Math.hypot(at.x - target.x, at.z - target.z) < 1.5) break;
        await advance(20);
      }
      const at = await pose();
      run.note("arrive", { target, at, helm: await helm() });
      await steer({ helm: false });
      return moveTo(target.x, target.z);
    };
    const shipView = (at: Vec, distance: number): View => ({
      focus: { x: at.x, y: at.y - 10, z: at.z }, distance, yaw: YAW, pitch: PITCH,
    });
    // The whole hull and a spot on the ground under its order in one frame: turned toward square on to the line between
    // them, and low enough to stay under the clouds.
    const orderView = (at: Vec, spot: Vec): View => {
      const across = Math.atan2(spot.z - at.z, spot.x - at.x) * 180 / Math.PI;
      // Turned at most 30 degrees off north: further round, the hull shows its end rather than its side.
      const off = (a: number) => ((a - YAW) % 360 + 540) % 360 - 180;
      const square = [across, across + 180].reduce((a, b) => Math.abs(off(a)) <= Math.abs(off(b)) ? a : b);
      const yaw = YAW + Math.max(-30, Math.min(30, off(square)));
      const points = [...hullBox(at), { ...spot, y: spot.y - 2 }, { ...spot, y: spot.y + 4 }];
      let fitted = fitView(points, yaw, 42, { left: .08, right: .92, top: .12, bottom: .9 });
      for (let pitch = 38; pitch >= 26 && fitted.focus.y + Math.sin(pitch * Math.PI / 180) * fitted.distance > 165; pitch -= 4) {
        fitted = fitView(points, yaw, pitch, { left: .08, right: .92, top: .12, bottom: .9 });
      }
      return fitted;
    };
    const landing = async (index: number) => {
      const text = (await read("drop_pod_launcher", index, "fire")).landing ?? "";
      const [x, y, z] = text.match(/-?\d+(\.\d+)?/g)?.map(Number) ?? [];
      return { x, y, z };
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
    await server.run(HELM_WATCH, { arm: true });

    // Opening: Diorama's map of the region, then down the zoom bar through the tabletop to the zeppelin.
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
    await clip("map", "Diorama's map zooms down the bar onto the zeppelin", 10, async () => {
      await sleepMs(900);
      await client.run(ZOOM_GLIDE, { from: far, to: stops.flat + (stops.map - stops.flat) * .55, seconds: 7.5,
        toward: { x: Math.round(ship.x), y: 125, z: Math.round(ship.z) } });
      await sleepMs(8800);
    });
    run.note("zoom", { stops, far });
    // The same view with its tools back: closed and opened again where the zoom left it, then the control mode with
    // the readings over the colony's things.
    const opened = await client.run(VIEW_GLIDE, { read: true });
    run.note("map-end", opened);
    await tapV(client);
    await tapV(client);
    await screen.waitFor(client, "OverheadScreen", { timeoutMs: 8_000 });
    await pickRtsTool(client);
    await client.run(LABELS, { shown: true });
    await client.run(GUI_SCALE, { scale: 3 });
    await view({ focus: { x: ship.x, y: ship.y - 8, z: ship.z }, distance: 62, yaw: YAW, pitch: PITCH });
    await input.move(client, { x: GUI.width - 6, y: GUI.height / 2 });
    await client.run(QUIET_TOASTS);
    await frames(client, 20);

    // 01 The helm: select the hull and right-click the plain. The view follows the hull as it flies.
    const target = { x: east.x - 60 - GUN.x, z: east.z - GUN.z };
    run.note("staffed", await staff());
    await clip("helm", "Select the zeppelin, right-click where the helm should take it", 8, async () => {
      await view(fitView(hullBox(await pose()), YAW, 40, { left: .12, right: .88, top: .2, bottom: .85 }), 2.2);
      await sleepMs(2600);
      run.note("helm-order", await helmOrder(target));
      await sleepMs(2400);
    });
    await clip("flight", "The helm flies the zeppelin to the site; the view follows the selected hull", 16, async () => {
      await sleepMs(300);
      await view({ ...shipView(await pose(), 110), pitch: 35 }, 3);
      await sleepMs(15500);
    });
    run.note("helm-watch", await server.run(HELM_WATCH, {}));
    run.note("arrived", await arrive(target));

    // 02 The gun deck: select it, pick the east side through the card's aim, then fire.
    {
      const at = await pose();
      await view({ focus: { x: (at.x + GUN.x + east.x) / 2, y: east.y, z: east.z + 4 }, distance: 95, yaw: YAW, pitch: 50 });
      await advance(20);
      await clip("aim", "Select the gun deck, pick the east side through its card", 8, async () => {
        await sleepMs(700);
        run.note("gun-select", await selectStation("gun_deck", 0, "folkways.card.target.aim"));
        await sleepMs(900);
        await clickElement(client, { id: "folkways.card.target.aim" });
        await sleepMs(700);
        await click(await project(east));
        await sleepMs(3500);
      });
      run.note("aim", await read("gun_deck", 0, "fire"));
      for (let i = 0; i < 30 && (await read("gun_deck", 0, "fire")).busy !== "Bool[on=false]"; i++) await advance(20);
      await clip("fire", "Fire from the card; the shell lands on the east side", 7, async () => {
        await sleepMs(900);
        await press("folkways.card.button.fire");
        // Over to the east side to see the shell land, as a player would pan.
        await view({ focus: { x: east.x - 6, y: east.y, z: east.z }, distance: 55, yaw: YAW, pitch: 42 }, 1.6);
        await sleepMs(5500);
      });
      run.note("fired", await read("gun_deck", 0, "fire"));
    }

    // 03 The bomb bay: the helm brings the bay over the west side, then the card releases the racks.
    {
      const over = { x: west.x - RACK.x, z: west.z - RACK.z };
      run.note("staffed", await staff());
      await clip("bomb-helm", "A helm order over the west side", 6, async () => {
        await view(fitView(hullBox(await pose()), YAW, 40, { left: .12, right: .88, top: .2, bottom: .85 }), 1.2);
        await sleepMs(1400);
        run.note("bomb-order", await helmOrder(over));
        await sleepMs(3500);
      });
      run.note("over-west", await arrive(over));
      const at = await pose();
      await view({ focus: { x: west.x, y: west.y + 8, z: west.z }, distance: 70, yaw: YAW, pitch: 58 });
      await advance(10);
      await clip("bomb", "Select the bomb bay and release its racks over the west side", 8, async () => {
        await sleepMs(700);
        run.note("bomb-select", await selectStation("bomb_bay", 0, "folkways.card.button.release"));
        await sleepMs(600);
        await press("folkways.card.button.release");
        await sleepMs(900);
        run.note("bomb-select-1", await selectStation("bomb_bay", 1, "folkways.card.button.release"));
        await sleepMs(500);
        await press("folkways.card.button.release");
        // Down under the hull to watch the bombs land on the west side.
        await view({ focus: { x: west.x, y: west.y + 3, z: west.z }, distance: 46, yaw: YAW, pitch: 28 }, 1.4);
        await sleepMs(4800);
      });
      run.note("bomb-at", at);
    }

    // 04 The squad: a box round the pod bay picks the riders, and their card offers Launch.
    {
      const land = { x: Math.round(area.x), z: area.maxZ + 5 };
      await moveTo(land.x - TUBES[1], land.z - TUBE_Z);
      run.note("reseat", await seat(false));
      run.note("pods", await server.run(PODS, { colony: colony_id, structure }));
      const at = await pose();
      const bay = TUBES.slice(0, 3).map(x => ({ x: at.x + x, y: at.y + DECK.y + 1.5, z: at.z + TUBE_Z }));
      await view({ focus: { x: at.x, y: at.y + DECK.y, z: at.z + 6 }, distance: 62, yaw: YAW, pitch: 56 });
      await advance(20);
      // The client learns the riders once the player has stood aboard a moment; pick until the card offers Launch.
      let ready = false;
      for (let i = 0; i < 20 && !ready; i++) {
        if (i % 2) await client.run(PICK, { residents: squad.riders });
        else await dragAround(bay);
        await advance(10);
        await sleepMs(300);
        ready = await offered("folkways.rts.unit.launch");
      }
      run.note("launch-offered", ready);
      run.note("realms", await server.run(REALMS, { player, colony: colony_id }));
      if (!ready) {
        await client.run(PICK, { residents: squad.riders });
        run.note("launch-pick-fallback", await offered("folkways.rts.unit.launch"));
      }
      const drops = await Promise.all([0, 1, 2].map(landing));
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
        run.note("launch-drag", await dragAround(bay));
        await sleepMs(1200);
        if (!(await offered("folkways.rts.unit.launch"))) await client.run(PICK, { residents: squad.riders });
        await press("folkways.rts.unit.launch");
        // The view follows the selected squad down; once the pods are down it settles back on the whole drop.
        await sleepMs(2200);
        await view(drop, 1.4);
        await sleepMs(4200);
      });
      run.note("landed", await people_());
      // The view orders only units in the commander's own realm: aboard, the riders; on the ground, the squad. The
      // commander's body steps down to the plain north of the site, out of the picture, to command the squad there.
      const off = { x: Math.round(area.x) - 6, z: area.minZ - 34 };
      for (let i = 0; i < 5; i++) {
        run.note("stand", await server.run(STAND, { player, x: off.x, y: await ground([off.x, off.z]), z: off.z }));
        await advance(10);
        if (String((await server.run(REALMS, { player, colony: colony_id })).player).startsWith("Dimension")) break;
      }
      run.note("grounded", await server.run(REALMS, { player, colony: colony_id }));
    }

    // The supply pod comes down on open ground north of the site. The hull stands off there from the attack on, its
    // shadow clear of the site.
    // A level, open patch (no trees: their leaves read as ground) just north of the site.
    const crateSpot = await (async () => {
      const level = async (x: number, z: number) => {
        const cells: number[][] = [];
        for (let i = -2; i <= 2; i++) for (let j = -2; j <= 2; j++) cells.push([x + i, z + j]);
        const heights = await server.run(GROUNDS, { at: cells });
        return Math.max(...heights) - Math.min(...heights);
      };
      for (const dz of [-8, -10, -12, -14, -16]) {
        for (const dx of [0, -4, 4, -8, 8, -12, 12]) {
          const at = { x: Math.round(area.x) + dx, z: area.minZ + dz };
          if (!insideSite(at.x, at.z, 3) && await level(at.x, at.z) === 0) return at;
        }
      }
      return { x: Math.round(area.x), z: area.minZ - 12 };
    })();
    run.note("crate-spot", crateSpot);

    // 05 Attack: the squad, out of its pods, takes the site.
    {
      run.note("clear", await moveTo(crateSpot.x - TUBES[3], crateSpot.z - TUBE_Z));
      const people = await people_();
      const floor = await ground([area.x, area.z]);
      await view(fitView([...people.map(p => ({ x: p.x, y: p.y, z: p.z })),
        { x: area.minX, y: floor, z: area.minZ }, { x: area.maxX, y: floor, z: area.maxZ }], YAW, 52,
        { left: .1, right: .7, top: .12, bottom: .88 }));
      await clip("attack", "Attack with the squad's card, on the site", 10, async () => {
        await sleepMs(800);
        if (!(await offered("folkways.rts.unit.attack"))) {
          await dragAround(people.map(p => ({ x: p.x, y: p.y + 1, z: p.z })));
          await sleepMs(700);
        }
        await press("folkways.rts.unit.attack");
        await sleepMs(500);
        const target = SITE;
        run.note("attack-at", target);
        await click(await project({ x: target.x, y: await ground([target.x, target.z]), z: target.z }));
        await sleepMs(1200);
        // Ctrl+1 keeps the squad on the first group card: picking a station later drops the selection, and a squad
        // left in no selection and on no card breaks up into its residents.
        await input.key(client, { keyCode: KEY_1, modifiers: ["ctrl"] });
        // The pointer off the field, so no resident's tooltip stands over the fight.
        await input.move(client, { x: GUI.width - 6, y: GUI.height / 2 });
        await sleepMs(6800);
      });
      // The fight, sped up: the server runs ahead while the camera rolls.
      await clip("fight", "The fight, sped up", 8, async () => {
        const end = Date.now() + 7600;
        while (Date.now() < end) await advance(20);
      });
      run.note("after-fight", await people_());
      run.note("units-after-fight", await client.run(UNITS));
    }

    // 06 Recall the squad and mark the site for looting.
    const crateAt: Vec = await landing(3);
    // The loot box: round the whole site, two blocks out.
    const loot = { minX: area.minX - 2, maxX: area.maxX + 2, minZ: area.minZ - 2, maxZ: area.maxZ + 2 };
    run.note("loot-box", loot);
    const box = { min: [loot.minX, y - 2, loot.minZ], max: [loot.maxX, y + 2, loot.maxZ], ids: squadIds };
    const before = await server.run(HOARD, box);
    run.note("hoard-before", before);
    {
      await moveTo(crateSpot.x - TUBES[3], crateSpot.z - TUBE_Z);
      Object.assign(crateAt, await landing(3));
      run.note("crate-landing", crateAt);
      const floor = await ground([area.x, area.z]);
      // The site and the ground where the crate will land, the hull standing off past the top of the picture.
      const siteAndCrate = [{ x: loot.minX, y: floor, z: loot.minZ }, { x: loot.maxX, y: floor, z: loot.maxZ },
        { x: loot.minX, y: floor, z: loot.maxZ }, { x: loot.maxX, y: floor, z: loot.minZ },
        { ...crateAt, x: crateAt.x - 2 }, { ...crateAt, x: crateAt.x + 2 }];
      await view(fitView(siteAndCrate, YAW, 58, { left: .1, right: .7, top: .14, bottom: .86 }));
      await advance(5);
      await clip("loot", "Select the squad, Loot area, and click two opposite corners round the site", 7, async () => {
        await tick.freeze(server, true);
        await sleepMs(700);
        // The squad comes back from its group card, whole.
        await recall();
        await sleepMs(900);
        run.note("loot-recalled", { offered: await offered("folkways.rts.unit.loot"), units: await client.run(UNITS) });
        await press("folkways.rts.unit.loot");
        await sleepMs(800);
        await click(await project({ x: loot.minX, y: floor, z: loot.minZ }));
        await sleepMs(900);
        await input.move(client, await project({ x: loot.maxX, y: floor, z: loot.maxZ }));
        await sleepMs(500);
        await click(await project({ x: loot.maxX, y: floor, z: loot.maxZ }));
        await input.move(client, { x: GUI.width - 6, y: GUI.height / 2 });
        await sleepMs(2000);
      });
      run.note("loot-order", await people_());
    }

    // 07 Follow the squad from chest to chest as it fills its packs.
    {
      let looted = 0;
      await clip("carry", "The squad packs the site's loot, sped up", 12, async () => {
        const start = Date.now();
        const squadNow = await people_();
        await view(fitView([...squadNow.map(p => ({ x: p.x, y: p.y, z: p.z })),
          { x: area.minX, y, z: area.minZ }, { x: area.maxX, y, z: area.maxZ }], YAW, 50,
          { left: .1, right: .7, top: .14, bottom: .86 }), 1.5);
        let haul = await server.run(HOARD, box);
        let lastGain = 0;
        while (haul.chests && haul.free && looted < 1200 && Date.now() - start < 11500) {
          await advance(50);
          looted += 50;
          const next = await server.run(HOARD, box);
          if (next.packs > haul.packs) lastGain = looted;
          haul = next;
          if (haul.packs > before.packs && looted - lastGain >= 600) break;
          const delay = start + looted * 9 - Date.now();
          if (delay > 0) await sleepMs(delay);
        }
      });
      const after = await server.run(HOARD, box);
      run.note("looted-ticks", looted);
      run.note("hoard-after", after);
      run.note("squad-after-loot", await people_());
      run.note("group-after-loot", await server.run(GROUP_DIAG, { colony: colony_id, resident: squadIds[0] }).catch(e => String(e).slice(0, 400)));
      const taken = before.chests - after.chests;
      if (taken <= 0 || taken !== after.packs - before.packs || (after.chests > 0 && after.free > 0)) {
        throw new Error(`Incomplete or unaccounted loot: ${JSON.stringify({ before, after })}`);
      }
    }

    // Drop supplies only after measuring the haul. The squad automatically fetches bread and arrows.
    {
      const floor = await ground([area.x, area.z]);
      const at = await pose();
      const tube = { x: at.x + TUBES[3], y: at.y + DECK.y + 1.5, z: at.z + TUBE_Z };
      // Over the site toward the hull beyond it: the tube, the ground under it and the site's near edge in one picture.
      await view(fitView([tube, { ...crateAt, x: crateAt.x - 4 }, { ...crateAt, x: crateAt.x + 4 },
        { x: area.minX, y: floor, z: area.minZ + 6 }, { x: area.maxX, y: floor, z: area.minZ + 6 }], YAW, 40,
        { left: .12, right: .7, top: .12, bottom: .88 }));
      await clip("crate", "Fire the supply pod from its tube's card", 7, async () => {
        await tick.freeze(server, true);
        await sleepMs(700);
        run.note("crate-select", await selectStation("drop_pod_launcher", 3, "folkways.card.button.fire"));
        await sleepMs(600);
        await tick.freeze(server, false);
        await press("folkways.card.button.fire");
        // Down and round to the ground under the tube from the east, low and close enough that the crate reads as it
        // lands, the site behind it and the hull above the picture.
        await view({ focus: { x: crateAt.x, y: crateAt.y + 1.5, z: crateAt.z + 2 }, distance: 20, yaw: 90, pitch: 16 }, 1.6);
        await sleepMs(4600);
      });
      run.note("tube-3-after", await server.run(READ, { colony: colony_id, structure, label: "drop_pod_launcher", index: 3, part: "fire" }));
      run.note("crates", await server.run(CRATES, { colony: colony_id, x: area.x, z: area.z }));
      await input.key(client, { keyCode: 256 });
    }

    // 08 Extraction: the helm brings the winch over the squad where it finished looting, the basket comes down,
    // the squad steps on and the winch winds it in.
    {
      const waiting = await people_();
      const centre = { x: waiting.reduce((t, p) => t + p.x, 0) / waiting.length,
        z: waiting.reduce((t, p) => t + p.z, 0) / waiting.length };
      // The basket comes down near the squad on a patch of open, level ground clear of the site.
      let drop = { x: Math.round(centre.x), z: Math.round(centre.z) + 5 };
      search: for (const r of [4, 6, 8, 10, 12, 14]) {
        for (const [dx, dz] of [[0, -1], [1, 0], [-1, 0], [1, -1], [-1, -1], [0, 1], [1, 1], [-1, 1]]) {
          const at = { x: Math.round(centre.x) + dx * r, z: Math.round(centre.z) + dz * r };
          if (insideSite(at.x, at.z, 4) || Math.hypot(at.x - crateAt.x, at.z - crateAt.z) < 4) continue;
          const cells: number[][] = [];
          for (let i = -2; i <= 2; i++) for (let j = -2; j <= 2; j++) cells.push([at.x + i, at.z + j]);
          const heights = await Promise.all(cells.map(c => ground(c)));
          if (Math.max(...heights) - Math.min(...heights) === 0) {
            drop = at;
            break search;
          }
        }
      }
      run.note("drop", drop);
      const over = { x: drop.x - WINCH.x, z: drop.z - WINCH.z };
      const floor = await ground([drop.x, drop.z]);
      await click({ x: GUI.width * .3, y: GUI.height * .72 });
      run.note("staffed", await staff());
      await clip("return", "A helm order brings the winch over the squad", 7, async () => {
        await view(orderView(await pose(), { x: drop.x, y: floor, z: drop.z }), 1.2);
        await sleepMs(1400);
        run.note("return-order", await helmOrder(over));
        await sleepMs(3500);
      });
      run.note("over-squad", await arrive(over));
      // The winch's room and the ground under it in one picture, for the box round the station.
      const hoist: View = { focus: { x: drop.x, y: floor + 26, z: drop.z }, distance: 78, yaw: YAW, pitch: 30 };
      await view(hoist);
      await advance(10);
      await clip("lower", "The winch card: lower the basket", 9, async () => {
        await sleepMs(600);
        run.note("winch-select", await selectStation("winch", 0, "folkways.card.button.lower"));
        await sleepMs(600);
        await press("folkways.card.button.lower");
        await view({ focus: { x: drop.x, y: floor + 4, z: drop.z }, distance: 40, yaw: YAW, pitch: 30 }, 2);
        await sleepMs(7000);
      });
      for (let i = 0; i < 40 && (await read("winch", 0, "lower")).state !== "Text[value=down]"; i++) await advance(20);
      const basket = (await read("winch", 0, "lower")).basket?.match(/-?\d+(\.\d+)?/g)?.map(Number) ?? [drop.x, floor, drop.z];
      run.note("lowered", basket);
      // Up to the basket's near edge: its floor is a contraption, which no order can name as ground.
      const beside = { x: basket[0], y: await ground([basket[0], basket[2] + 2]), z: basket[2] + 2 };
      await clip("board", "Box the squad and send it to the basket", 9, async () => {
        await sleepMs(500);
        const people = await people_();
        await click({ x: GUI.width * .3, y: GUI.height * .72 });
        // Over both the squad and the basket.
        const xs = [...people.map(p => p.x), basket[0]], zs = [...people.map(p => p.z), basket[2]];
        const reach = Math.max(Math.max(...xs) - Math.min(...xs), Math.max(...zs) - Math.min(...zs));
        await view({ focus: { x: (Math.min(...xs) + Math.max(...xs)) / 2, y: beside.y,
          z: (Math.min(...zs) + Math.max(...zs)) / 2 }, distance: Math.max(36, 24 + reach * 1.6), yaw: YAW, pitch: 48 }, 1);
        await sleepMs(1200);
        await recall();
        await sleepMs(700);
        await click(await project(beside), "right");
        await input.move(client, { x: GUI.width - 6, y: GUI.height / 2 });
        await sleepMs(7000);
      });
      for (let i = 0; i < 20 && (await read("winch", 0, "raise")).riders !== "Real[value=3.0]"; i++) await advance(10);
      run.note("by-basket", { basket, people: await people_(), winch: await read("winch", 0, "raise") });
      await clip("raise", "The winch card: raise the basket with the squad aboard, all the way into the hull", 16, async () => {
        await view(hoist, .9);
        await sleepMs(1100);
        run.note("winch-select-raise", await selectStation("winch", 0, "folkways.card.button.raise"));
        await sleepMs(150);
        await press("folkways.card.button.raise");
        await sleepMs(1500);
        run.note("raising", await read("winch", 0, "raise"));
        await view({ focus: { x: basket[0], y: basket[1] + 14, z: basket[2] }, distance: 48, yaw: YAW, pitch: 22 }, 4);
        await sleepMs(13000);
      });
      run.note("raised", await read("winch", 0, "raise"));
      run.note("squad-end", await people_());
    }

    // 09 Pull back over the site and the zeppelin beyond.
    {
      const floor = await ground([area.x, area.z]);
      await click({ x: GUI.width * .3, y: GUI.height * .72 });
      await view({ focus: { x: area.x, y: floor, z: area.z }, distance: 45, yaw: 0, pitch: 48 });
      await advance(5);
      await clip("end", "The view pulls back over the site", 9, async () => {
        await sleepMs(400);
        await view({ focus: { x: area.x, y: floor + 14, z: area.z + 14 }, distance: 110, yaw: 20, pitch: 38 }, 7.8);
        await sleepMs(8400);
      });
    }
    expect(true).toBe(true);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(info);
  }
});

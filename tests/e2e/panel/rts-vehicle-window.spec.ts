import { rules } from "../../platforms/game-rules";
import path from "node:path";
import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, media, tick, type MinecraftClient, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements, waitForElement } from "../../ldlib2";
import { waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { frames } from "../../shared/harness/bw-helpers";
import { BUDGET } from "../../shared/harness/budgets";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";
import { mustCommand } from "../../shared/ui/world-ui";
import { PREPARE_RESIDENTS, PROJECT, READ_CLIENT, type Vec } from "../../shared/combat/rts-fixtures";
import { foundBookColony, layFloor, openRtsTool } from "../../shared/combat/overhead";
import { SPAWN, SELECT_VEHICLES } from "../../shared/combat/rts-vehicle";

// The profile loads the capture fixture so NeoForge checks the active EGL context, keeping Superb Warfare
// feature validation intact even with the early window disabled.
const CONFIG = process.env.FOLKWAYS_WARFARE_RTS_CONFIG ?? "blockwright.toml#warfare-rts";
const WINDOW = "folkways.window.folkways_rts_unit";
const DETAILS = "folkways.window.folkways_rts_unit_details";
const SECOND_HULL = process.env.FOLKWAYS_SECOND_HULL ?? "superbwarfare:bmp_2";

type Units = {
  units: { id: string; kind: string; members: number; seats: number; reserved: number; aboard: number;
    facility: boolean; routePoints: number; cycleStart: number; passengers: boolean }[];
  focus: string; selected: string[]; vehicles: string[]; controlPending: boolean;
};

const UNIT = "folkways.rts.unit.";
const OPERATION = `${UNIT}operation.`;

test("RTS vehicle selection manages crews and profiles and runs the hull's default card", async ({}, testInfo) => {
  test.setTimeout(BUDGET.standard);
  let pair: E2EPair | undefined;
  const shots = testInfo.outputPath("shots");
  try {
    const run = newRunId();
    pair = await launchPair({
      config: CONFIG,
      server: { instance: `rts-vehicle-server-${run}` },
      client: { instance: `rts-vehicle-client-${run}` },
      snapshot: { entityTypes: ["folkways_vanilla:resident", "superbwarfare:lav_150", "superbwarfare:bmp_2",
        "superbwarfare:ah_6", "superbwarfare:a_10a"] },
    });
    const { server, client } = pair;
    if (await client.run(FIT_WINDOW)) {
      await frames(client, 5);
    }
    const shoot = async (name: string) => {
      // Park the pointer off the window so a button's tooltip does not cover the shot.
      await input.move(client, { x: 4, y: 120 });
      await frames(client, 3);
      await media.screenshot(client, { path: path.join(shots, `${name}.png`) });
    };
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    for (const command of ["difficulty peaceful", rules.noMobSpawning, rules.fixedTime,
      "time set noon"]) {
      await mustCommand(server, command);
    }
    await layFloor(server, { x: origin.x - 24, z: origin.z - 19 }, { x: origin.x + 24, z: origin.z + 28 }, origin.y,
      "minecraft:smooth_stone", 6);
    const { colony } = await foundBookColony(server, client, player.name, origin, 6);
    const residents = await server.run(PREPARE_RESIDENTS, { colony, ...origin, count: 6 });
    expect(residents).toHaveLength(6);
    const lav = await server.run(SPAWN, { type: "superbwarfare:lav_150", x: origin.x - 7, y: origin.y, z: origin.z + 15 });
    // BMP-2 exercises the weapon-name fallback for its unnamed MG seats as well as mixed selection.
    const bmp = await server.run(SPAWN, { type: SECOND_HULL, x: origin.x + 8, y: origin.y, z: origin.z + 15 });
    // Check each airframe, including aircraft with native flight capabilities.
    const heli = await server.run(SPAWN, { type: "superbwarfare:ah_6", x: origin.x + 17, y: origin.y, z: origin.z + 2 });
    const jet = await server.run(SPAWN, { type: "superbwarfare:a_10a", x: origin.x - 14, y: origin.y, z: origin.z - 9 });
    await mustCommand(server, `tp ${player.name} ${origin.x + 0.5} ${origin.y} ${origin.z + 2.5} 0 0`);
    await tick.sprint(server, 10);
    await frames(client, 10);
    await openRtsTool(client);
    await waitUnits(client, server, "unit roster lists every vehicle",
      value => [lav, bmp, heli, jet].every(id => value.units.some(unit => unit.id === id)));
    await shoot("01-overview");

    // Residents stroll. Two stand clear of the rest, so that the drag takes just those two and the others stay free to
    // crew the vehicles.
    const spots = residents.map((_, index) => index < 2 ? { x: origin.x - 0.5 + index * 2, z: origin.z + 5.5 }
      : { x: origin.x + 6.5 + (index % 2) * 2, z: origin.z + 4.5 + Math.floor(index / 2) * 2 });
    await server.run(HOLD_STILL, { entities: residents.join(","), held: true });
    for (const [index, resident] of residents.entries()) {
      await mustCommand(server, `tp ${resident} ${spots[index].x} ${origin.y} ${spots[index].z}`);
    }
    // The client glides a moved body to its place over some ticks of its own. From 1.20.3 on it runs none in a frozen
    // world, nor while the server sprints: only stepping gives it the same ticks.
    await tick.step(server, 10);
    let before = "";
    await expect.poll(async () => {
      await frames(client, 10);
      const places = await client.run(PLACES, { entities: residents.join(",") });
      const still = JSON.stringify(places) === before;
      before = JSON.stringify(places);
      return still && places.every((place, index) =>
        Math.hypot(place.x - spots[index].x, place.z - spots[index].z) < 1);
    }, { timeout: 30_000, intervals: [100] }).toBe(true);
    await server.run(HOLD_STILL, { entities: residents.join(","), held: false });
    // A squad forms once a selection is ordered; its command card sits at the bottom right.
    await dragAround(client, origin, residents.slice(0, 2));
    await rightClickGround(client, { x: origin.x, y: origin.y, z: origin.z + 4 });
    const squad = await waitUnits(client, server, "squad focused", value => value.units.some(unit => unit.kind === "SQUAD"
      && unit.id === value.focus));
    expect(squad.units.find(unit => unit.id === squad.focus)?.members).toBe(2);
    await waitForElement(client, { id: WINDOW });
    await frames(client, 5);
    await shoot("02-squad-window");

    // Clicking an unowned vehicle in the world selects it alone and shows crew management.
    await clickEntity(client, origin, lav);
    await waitUnits(client, server, "LAV focused", value => value.focus === lav && value.selected.length === 0);
    await waitForElement(client, { id: WINDOW });
    await waitForElement(client, { id: "folkways.card.body" }, { state: "absent" });
    await waitForElement(client, { id: "folkways.rts.unit.board" });
    await frames(client, 5);
    await shoot("03-vehicle-window-empty");

    // Board fills the empty seats with the nearest idle residents; the window lists them as on the way, then seated.
    await clickElement(client, { id: "folkways.rts.unit.board" });
    const reserved = await waitUnits(client, server, "seats reserved", value =>
      (value.units.find(unit => unit.id === lav)?.reserved ?? 0) > 0);
    expect(reserved.focus).toBe(lav);
    await frames(client, 5);
    await shoot("04-vehicle-window-boarding");
    const seated = await waitUnits(client, server, "crew seated", value =>
      (value.units.find(entry => entry.id === lav)?.aboard ?? 0) > 0, 1600);
    const crew = seated.units.find(unit => unit.id === lav)!;
    expect(crew.aboard).toBeGreaterThan(0);
    await waitUnits(client, server, "the crewed hull is a facility", value =>
      value.units.find(entry => entry.id === lav)?.facility === true);
    await waitForElement(client, { id: "folkways.rts.unit.release_idle" });
    await frames(client, 5);
    await shoot("05-command-card-seated");
    // A vehicle's seats, stock and weapon rules come from its profile: the card only picks which profile, and has no
    // details window.
    await waitForElement(client, { id: "folkways.rts.unit.details" }, { state: "absent" });
    await clickElement(client, { id: "folkways.rts.unit.profile.change" });
    await frames(client, 5);
    await media.screenshot(client, { path: path.join(shots, "05b-profile-picker.png") });
    // Esc closes the picker first; the vehicle stays selected and its card stays.
    await input.key(client, { keyCode: 256 });
    await frames(client, 3);
    await waitForElement(client, { id: "folkways.choice" }, { state: "absent" });
    await waitUnits(client, server, "LAV still focused after Esc", value => value.focus === lav);
    await waitForElement(client, { id: WINDOW });
    // A right-click on the ground runs the card's default command.
    await rightClickGround(client, { x: origin.x, y: origin.y, z: origin.z + 8 });
    await waitUnits(client, server, "the LAV drives to the clicked ground", value =>
      (value.units.find(unit => unit.id === lav)?.routePoints ?? 0) > 0);
    await clickElement(client, { id: OPERATION + "stop" });
    await waitUnits(client, server, "the LAV stops", value =>
      value.units.find(unit => unit.id === lav)?.routePoints === 0);

    // Holding Shift queues places: the pick stays armed until Esc, and the hull's route shows them all.
    await clickElement(client, { id: OPERATION + "move" });
    for (const [index, point] of [{ x: origin.x - 2, y: origin.y, z: origin.z + 8 },
      { x: origin.x + 2, y: origin.y, z: origin.z + 11 }].entries()) {
      const at = await client.run(PROJECT, { ...point, entity: "" });
      await input.move(client, { x: at.x, y: at.y });
      await frames(client, 3);
      if (index === 0) {
        await media.screenshot(client, { path: path.join(shots, "05c-move-hint.png") });
      }
      await input.click(client, { x: at.x, y: at.y }, { button: "left", modifiers: ["shift"] });
      await waitUnits(client, server, `${index + 1} places on the route`, value =>
        value.units.find(unit => unit.id === lav)?.routePoints === index + 1);
    }
    // Picking the first place again closes a patrol loop.
    const loop = await client.run(PROJECT, { x: origin.x - 2, y: origin.y, z: origin.z + 8, entity: "" });
    await input.move(client, { x: loop.x, y: loop.y });
    await frames(client, 3);
    await media.screenshot(client, { path: path.join(shots, "05d-loop-hint.png") });
    await input.click(client, { x: loop.x, y: loop.y }, { button: "left", modifiers: ["shift"] });
    await waitUnits(client, server, "the patrol loop is closed", value =>
      value.units.find(unit => unit.id === lav)?.cycleStart === 0);
    await media.screenshot(client, { path: path.join(shots, "05e-patrol-loop.png") });
    await input.key(client, { keyCode: 256 });
    await clickElement(client, { id: OPERATION + "stop" });
    await waitUnits(client, server, "the stop drops the queue", value =>
      value.units.find(unit => unit.id === lav)?.routePoints === 0);

    // A vehicle with residents is a mixed selection: the card stays with the shared commands, details close.
    await dragAround(client, origin, residents.slice(0, 2));
    await clickEntity(client, origin, bmp, ["shift"]);
    const mixed = await waitUnits(client, server, "mixed selection", value => value.vehicles.includes(bmp)
      && value.selected.length > 0);
    expect(mixed.focus).toBe("");
    await waitForElement(client, { id: WINDOW });
    await waitForElement(client, { id: DETAILS }, { state: "absent" });
    await frames(client, 5);
    await shoot("06-mixed-selection");

    // The colony owns an aircraft once its crew is called; each airframe has its own card, several show what they share.
    // Whoever is called counts as on foot until seated, so each crew takes its seats before the next is called.
    for (const aircraft of [heli, jet]) {
      await selectVehicles(client, [aircraft]);
      await clickElement(client, { id: UNIT + "board" });
      await waitUnits(client, server, "the aircraft is a facility", value =>
        value.units.find(unit => unit.id === aircraft)?.facility === true);
      await waitUnits(client, server, "the aircraft's crew seated", value => {
        const unit = value.units.find(entry => entry.id === aircraft);
        return unit !== undefined && unit.aboard > 0 && unit.aboard === unit.reserved;
      }, 1600);
    }
    const altitudes = ["altitude_low", "altitude_cruise", "altitude_high"];
    for (const [ids, shot, present, absent] of [
      [[lav], "07-card-ground", ["move", "attack", "stop"], ["land", "loiter", ...altitudes]],
      [[heli], "08-card-helicopter", ["move", "attack", "stop", "land", ...altitudes], ["loiter"]],
      [[jet], "09-card-fixed-wing", ["loiter", "land", ...altitudes], ["move", "attack", "stop"]],
      [[lav, heli], "10-card-mixed-airframes", ["move", "attack", "stop"], ["land", ...altitudes]],
    ] as const) {
      await selectVehicles(client, [...ids]);
      await expectCard(client, ["crew", "board", "disembark", "release_idle",
        ...present.map(name => `operation.${name}`)], absent.map(name => `operation.${name}`));
      await shoot(shot);
    }
    await waitForElement(client, { id: UNIT + "unload" }, { state: "absent" });

    // A selected squad embarks into the LAV's berths; its card offers Unload squads only while a squad is aboard.
    // The crews were taken from whoever stood nearest, so ask who is still on foot, and bring them into view.
    const walkers = await server.run(ON_FOOT, { residents });
    expect(walkers.length).toBeGreaterThan(0);
    for (const [index, resident] of walkers.entries()) {
      await mustCommand(server, `tp ${resident} ${origin.x + index * 2}.5 ${origin.y} ${origin.z + 12}.5`);
    }
    await tick.sprint(server, 2);
    await frames(client, 5);
    await dragAround(client, origin, walkers);
    await waitUnits(client, server, "passengers selected", value =>
      value.selected.length > 0 && value.vehicles.length === 0 && !value.controlPending);
    await clickElement(client, { id: UNIT + "board" });
    expect((await client.run(READ_CLIENT)).armed).toBe("BOARD");
    await clickEntity(client, origin, lav);
    await waitUnits(client, server, "squad aboard the LAV", value =>
      value.units.some(unit => unit.id === lav && unit.passengers), 400);
    await selectVehicles(client, [lav]);
    await expectCard(client, ["crew", "board", "disembark", "unload", "release_idle"], []);
    await shoot("11-card-squad-aboard");
    await clickElement(client, { id: UNIT + "unload" });
    await waitUnits(client, server, "squad unloaded", value =>
      value.units.some(unit => unit.id === lav && !unit.passengers));
    await waitForElement(client, { id: UNIT + "unload" }, { state: "absent" });
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

async function selectVehicles(client: MinecraftClient, ids: string[]) {
  await client.run(SELECT_VEHICLES, { ids });
  await frames(client, 5);
  await waitForElement(client, { id: WINDOW });
}

async function expectCard(client: MinecraftClient, present: string[], absent: string[]) {
  // A crew control can be visible but disabled, for example Disembark on an empty aircraft.
  const elements = await panelElements(client);
  for (const name of present) {
    expect(elements.some(element => element.id === UNIT + name && element.displayed && element.visible), name).toBe(true);
  }
  for (const name of absent) {
    expect(elements.some(element => element.id === UNIT + name), name).toBe(false);
  }
}

const HOLD_STILL = defineTask<{ entities: string; held: boolean }, boolean>({
  name: "folkways.rts-vehicle-window.hold-still", side: "server",
  source: javaTask({
    imports: ["java.util.UUID", "net.minecraft.server.MinecraftServer", "net.minecraft.world.entity.Mob"],
    body: `
var level = ((MinecraftServer) ctx.server()).overworld();
for (String id : Args.of(ctx).string("entities").split(",")) {
  ((Mob) level.getEntity(UUID.fromString(id))).setNoAi(Args.of(ctx).flag("held", true));
}
return true;
`,
  }),
});

const PLACES = defineTask<{ entities: string }, { x: number; z: number }[]>({
  name: "folkways.rts-vehicle-window.places", side: "client",
  source: javaTask({
    imports: ["java.util.ArrayList", "net.minecraft.client.Minecraft"],
    body: `
var bodies = new java.util.HashMap<String, net.minecraft.world.entity.Entity>();
for (var entity : Minecraft.getInstance().level.entitiesForRendering()) { bodies.put(entity.getUUID().toString(), entity); }
var places = new ArrayList<Map<String, Object>>();
for (String id : Args.of(ctx).string("entities").split(",")) {
  var body = bodies.get(id);
  places.add(Map.of("x", body == null ? 1e9 : body.getX(), "z", body == null ? 1e9 : body.getZ()));
}
return places;
`,
  }),
});

const RENEW_SELECTION = defineTask<void, boolean>({
  name: "folkways.rts-vehicle-window.renew-selection", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.command.combat.net.CombatPackets"],
    body: `return CombatPackets.heartbeat();`,
  }),
});

async function waitUnits(client: MinecraftClient, server: MinecraftServer, what: string,
  done: (value: Units) => boolean, maxTicks = 200): Promise<Units> {
  let last: Units | undefined;
  for (let ticks = 0; ticks <= maxTicks; ticks += 10) {
    last = await client.run(READ_UNITS);
    if (done(last)) {
      return last;
    }
    // The server drops a selection its client has not renewed for 100 ticks. The client renews by its own clock, which
    // sprinting leaves behind.
    await client.run(RENEW_SELECTION, undefined);
    await tick.sprint(server, 10);
    await frames(client, 3);
  }
  throw new Error(`${what} did not happen: ${JSON.stringify(last)}`);
}

async function clickEntity(client: MinecraftClient, origin: Vec, entity: string, modifiers: ("shift")[] = []) {
  const at = await client.run(PROJECT, { ...origin, entity });
  await input.click(client, { x: at.x, y: at.y }, { button: "left", modifiers });
}

async function rightClickGround(client: MinecraftClient, point: Vec) {
  const at = await client.run(PROJECT, { ...point, entity: "" });
  await input.click(client, { x: at.x, y: at.y }, { button: "right" });
}

async function dragAround(client: MinecraftClient, origin: Vec, entities: string[]) {
  const boxes = await Promise.all(entities.map(entity => client.run(PROJECT, { ...origin, entity })));
  const from = { x: Math.min(...boxes.map(box => box.left)) - 6, y: Math.min(...boxes.map(box => box.top)) - 6 };
  const to = { x: Math.max(...boxes.map(box => box.right)) + 6, y: Math.max(...boxes.map(box => box.bottom)) + 6 };
  await input.drag(client, { from, to, steps: 8, button: "left" });
}

// On a smaller X display GLFW clamps the pointer to the monitor edge, even when the screenshot
// contains the entire window. Keep the profile's 800 x 450 logical layout at single scale there.
const FIT_WINDOW = defineTask<void, boolean>({
  name: "folkways.rts-vehicle-window.fit-display", side: "client",
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "org.lwjgl.glfw.GLFW"],
    body: `
var mc = Minecraft.getInstance();
var window = mc.getWindow();
var monitor = window.findBestMonitor();
if (monitor == null) return false;
var mode = monitor.getCurrentMode();
if (mode == null || (window.getScreenWidth() <= mode.getWidth() && window.getScreenHeight() <= mode.getHeight())) {
  return false;
}
int width = Math.min(window.getGuiScaledWidth(), mode.getWidth());
int height = Math.min(window.getGuiScaledHeight(), mode.getHeight());
window.setWindowed(width, height);
GLFW.glfwSetWindowPos(window.getWindow(), monitor.getX() + (mode.getWidth() - width) / 2,
    monitor.getY() + (mode.getHeight() - height) / 2);
mc.options.guiScale().set(1);
mc.resizeDisplay();
return true;`,
  }),
});

const ON_FOOT = defineTask<{ residents: string[] }, string[]>({
  name: "folkways.rts-vehicle-window.on-foot", side: "server",
  source: javaTask({
    imports: ["java.util.ArrayList", "java.util.UUID", "net.minecraft.server.MinecraftServer"],
    body: `
var out=new ArrayList<String>();
for(var level:((MinecraftServer)ctx.server()).getAllLevels()){
  for(var id:Args.of(ctx).strings("residents")){
    var entity=level.getEntity(UUID.fromString(id));
    if(entity!=null&&!entity.isPassenger())out.add(id);
  }
}
return out;`,
  }),
});

const READ_UNITS = defineTask<void, Units>({
  name: "folkways.rts-vehicle-window.read-units", side: "client",
  source: javaTask({
    imports: ["java.util.Map", "java.util.Set", "java.util.List", "java.util.ArrayList",
      "io.github.izakyl.folkways.core.front.api.ui.OverheadTools",
      "io.github.izakyl.folkways.core.command.combat.net.ClientUnits"],
    body: `
var units=new ArrayList<Map<String,Object>>();
for(var unit:ClientUnits.units()){
  long reserved=unit.seats().stream().filter(seat->seat.occupant().isPresent()).count();
  long aboard=unit.seats().stream().filter(seat->seat.occupant().map(id->{
    var mc=net.minecraft.client.Minecraft.getInstance();
    for(var e:mc.level.entitiesForRendering()){if(e.getUUID().equals(id))return e.getVehicle()!=null&&e.getVehicle().getUUID().equals(unit.id());}
    return false;}).orElse(false)).count();
  units.add(Map.of("id",unit.id().toString(),"kind",unit.kind().name(),"members",unit.members().size(),
    "seats",unit.seats().size(),"reserved",reserved,"aboard",aboard,
    "passengers",unit.passengers(),
    "routePoints",unit.status().route().points().size(),"cycleStart",unit.status().route().cycleStart(),"facility",unit.facility().isPresent()));
}
var handler=OverheadTools.selectedHandler().orElse(null);
String focus="";List<String> selected=List.of();List<String> vehicles=List.of();
if(handler!=null&&handler.getClass().getName().endsWith(".CombatController")){
  var type=handler.getClass();
  var f=type.getDeclaredMethod("focus");f.setAccessible(true);
  focus=((java.util.Optional<?>)f.invoke(handler)).map(u->((io.github.izakyl.folkways.core.command.combat.net.UnitSnapshot.Unit)u).id().toString()).orElse("");
  var s=type.getDeclaredField("selected");s.setAccessible(true);selected=((Set<?>)s.get(handler)).stream().map(Object::toString).toList();
  var v=type.getDeclaredField("vehicles");v.setAccessible(true);vehicles=((Set<?>)v.get(handler)).stream().map(Object::toString).toList();
}
return Map.of("units",units,"focus",focus,"selected",selected,"vehicles",vehicles,
    "controlPending",io.github.izakyl.folkways.core.command.combat.net.CombatPackets.controlPending());`,
  }),
});

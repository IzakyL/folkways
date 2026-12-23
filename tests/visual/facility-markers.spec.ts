import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, tick } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements, waitForElement } from "../ldlib2";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { box, picture, share } from "../shared/capture/pixels";
import { CONFIG_PATH, VisualRun } from "../shared/capture/visual-kit";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { foundBookColony, layFloor, openRtsTool } from "../shared/combat/overhead";
import { MENUS, VIEW_FROM } from "../shared/combat/readings";
import { PROJECT_POINT, RESIZE, type Vec } from "../shared/combat/rts-fixtures";
import { STATIONS } from "../shared/combat/stations";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { mustCommand } from "../shared/ui/world-ui";

const PROFILE = `${CONFIG_PATH}#visual-stations`;
const MENU = "folkways.window.folkways_menu";
const SCALE = 2;
// The colour a selected facility's path and end marker are drawn in (CombatController.PATH, #FF776E).
const pathInk = (r: number, g: number, b: number) => r > 225 && g > 90 && g < 150 && b > 80 && b < 140;

type Mark = { name: string; reading: string; x: number; y: number; z: number; screen: { x: number; y: number } | null };

// What the selected facilities' cards mark in the world: the end of each path overlay, where it shows on the screen.
const MARKS = defineTask<Record<string, never>, Mark[]>({
  name: "folkways.visual.facility-markers.marks", side: "client",
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "net.minecraft.world.phys.Vec3",
      "io.github.izakyl.folkways.core.front.client.ControlMenus",
      "io.github.izakyl.folkways.core.command.combat.net.ClientUnits",
      "io.github.izakyl.folkways.core.facility.api.Operating"],
    body: `
var mc = Minecraft.getInstance();
var type = Class.forName("io.github.izakyl.folkways.core.command.client.CombatProjection");
var constructor = type.getDeclaredConstructor(Minecraft.class);
constructor.setAccessible(true);
var projection = constructor.newInstance(mc);
var point = type.getDeclaredMethod("point", Vec3.class);
point.setAccessible(true);
var out = new ArrayList<Object>();
for (var id : ControlMenus.opened()) {
  var name = ClientUnits.unit(id).map(unit -> unit.name().getString()).orElse("");
  var status = ClientUnits.facilityStatus(id);
  if (status.isEmpty()) continue;
  for (var overlay : status.get().overlays()) {
    if (!(overlay instanceof Operating.Overlay.Path path) || !path.endsAtMark() || path.points().isEmpty()) continue;
    var end = path.points().getLast();
    var row = new HashMap<String, Object>();
    row.put("name", name); row.put("reading", "");
    row.put("x", end.x); row.put("y", end.y); row.put("z", end.z);
    var pixel = ((Optional<?>) point.invoke(projection, end));
    if (pixel.isPresent()) {
      var px = pixel.get().getClass().getDeclaredMethod("x"); px.setAccessible(true);
      var py = pixel.get().getClass().getDeclaredMethod("y"); py.setAccessible(true);
      row.put("screen", Map.of("x", ((Number) px.invoke(pixel.get())).doubleValue(),
        "y", ((Number) py.invoke(pixel.get())).doubleValue()));
    }
    out.add(row);
  }
}
return out;`,
  }),
});

// Shows the facility of the station at a block as the book or a card shows one: selected in control mode, its card
// open beside it. Its block may stand under others, out of reach of a click from above.
const SHOW_STATION = defineTask<Vec, string>({
  name: "folkways.visual.facility-markers.show-station", side: "client",
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "net.minecraft.core.BlockPos",
      "io.github.izakyl.folkways.core.command.combat.net.ClientUnits",
      "io.github.izakyl.folkways.core.command.combat.net.UnitSnapshot", "io.github.izakyl.folkways.core.front.api.ui.Dock",
      "io.github.izakyl.folkways.core.front.client.ControlMenus"],
    body: `
var a = Args.of(ctx);
var mc = Minecraft.getInstance();
var at = new BlockPos((int) a.integer("x"), (int) a.integer("y"), (int) a.integer("z"));
var found = ClientUnits.units().stream().filter(unit -> unit.kind() == UnitSnapshot.Kind.FACILITY)
  .filter(unit -> unit.position().block(mc.level).distSqr(at) <= 2).findFirst();
if (found.isEmpty()) return ClientUnits.units().stream().filter(unit -> unit.kind() == UnitSnapshot.Kind.FACILITY)
  .map(unit -> unit.name().getString() + "@" + unit.position().block(mc.level).toShortString()).toList().toString();
ControlMenus.opened().forEach(ControlMenus::close);
return Dock.command(found.get().id()) ? found.get().id().toString() : "refused";`,
  }),
});

// What the gun director reads now, for a failure to say whether its mount stood assembled.
const GUN_READINGS = defineTask<Vec, Record<string, string>>({
  name: "folkways.visual.facility-markers.gun-readings", side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.facility.api.Controls", "io.github.izakyl.folkways.core.world.api.WorldPos",
      "net.minecraft.core.BlockPos", "net.minecraft.resources.ResourceLocation"],
    body: `
var a = Args.of(ctx);
var level = ctx.server().overworld();
var at = WorldPos.of(level, new BlockPos((int) a.integer("x"), (int) a.integer("y"), (int) a.integer("z")));
var out = new TreeMap<String, String>();
for (var signal : Controls.signals(level, at, ResourceLocation.parse("folkways_vanilla:gun_deck"))) {
  signal.readings().forEach((name, reading) -> out.put(name, reading.read(level).map(Object::toString).orElse("-")));
}
var centre = at.block(level);
for (var cell : BlockPos.betweenClosed(centre.offset(-3, -2, -3), centre.offset(3, 3, 3))) {
  var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(cell).getBlock()).toString();
  if (id.startsWith("createbigcannons:") || id.equals("minecraft:redstone_block")) {
    var where = WorldPos.of(level, cell.immutable());
    out.put(id + "@" + cell.toShortString(), level.getBlockState(cell).toString() + " parts="
      + Controls.signals(level, where).stream().map(signal -> signal.part() + ":" + signal.valid(level)).toList()
      + " entity=" + (level.getBlockEntity(cell) == null ? "-" : level.getBlockEntity(cell).saveWithoutMetadata(level.registryAccess()).getAllKeys()));
  }
}
out.put("contraptions", String.valueOf(level.getEntities((net.minecraft.world.entity.Entity) null,
  new net.minecraft.world.phys.AABB(centre).inflate(6), entity -> true).stream().map(e -> e.getType().toString()).toList()));
return out;`,
  }),
});

// The first block the pointer's ray from above meets at a screen point, in GUI pixels; null over the sky.
const GROUND_UNDER = defineTask<{ x: number; y: number }, Vec | null>({
  name: "folkways.visual.facility-markers.ground-under", side: "client",
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "net.minecraft.world.level.ClipContext",
      "net.minecraft.world.phys.HitResult", "io.github.izakyl.folkways.core.front.client.Overhead"],
    body: `
var a = Args.of(ctx);
var mc = Minecraft.getInstance();
var ray = Overhead.screenRay(a.number("x"), a.number("y"));
if (ray.isEmpty()) return null;
var end = ray.get().origin().add(ray.get().direction().scale(512));
var hit = mc.level.clip(new ClipContext(ray.get().origin(), end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE,
  mc.player));
if (hit.getType() == HitResult.Type.MISS) return null;
return Map.of("x", hit.getLocation().x, "y", hit.getLocation().y, "z", hit.getLocation().z);`,
  }),
});

// The world marks of the combat stations on a platform in the air, each selected from above in control mode: where a drop pod launcher's pod
// would land, where a bomb rack's bombs would fall, where the winch's basket hangs, and where the gun deck aims once a
// point on the ground is picked with its card's target. Each mark must be told to the client and drawn where its
// point shows on the screen.
test("facility world marks: drop landing, bomb impact, winch basket and the gun's picked aim", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const id = newRunId();
  const run = new VisualRun("facility-markers");
  run.note("profile", PROFILE);
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      config: PROFILE,
      server: { instance: `visual-facility-markers-server-${id}`, trace: tracePath("visual", "facility-markers-server") },
      client: { instance: `visual-facility-markers-client-${id}`, trace: tracePath("visual", "facility-markers-client") },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    for (const command of ["difficulty peaceful", "gamerule doMobSpawning false", "gamerule doDaylightCycle false",
      "time set noon"]) {
      await mustCommand(server, command);
    }
    await layFloor(server, { x: origin.x - 12, z: origin.z - 12 }, { x: origin.x + 12, z: origin.z + 12 }, origin.y);
    const { colony } = await foundBookColony(server, client, player.name, origin, 1);
    // The platform hangs ten blocks over the ground beside the colony, as the colony's finished building.
    const stations = await server.run(STATIONS, { x: origin.x + 16, y: origin.y + 10, z: origin.z - 20, colony });
    run.note("stations", stations);
    await mustCommand(server, `tp ${player.name} ${origin.x + 0.5} ${origin.y} ${origin.z + 0.5} 0 0`);
    await tick.sprint(server, 40);
    await client.run(RESIZE, { width: 1280, height: 720, scale: SCALE });
    await client.run(QUIET_TOASTS);
    await frames(client, 10);
    await openRtsTool(client);
    await tick.sprint(server, 20);

    const settle = async () => {
      await input.move(client, { x: 2, y: 2 });
      await frames(client, 6);
    };
    /** Selects the station standing at `at` as the book shows a facility, and waits for its menu. */
    const select = async (at: Vec) => {
      await client.run(VIEW_FROM, { at: { x: at.x + 0.5, y: at.y + 0.5, z: at.z + 0.5 }, distance: 22 });
      await expect.poll(async () => client.run(SHOW_STATION, at),
        { timeout: 15_000, message: `the station at ${JSON.stringify(at)} is a facility the client knows` })
        .toMatch(/^[0-9a-f-]{36}$/);
      await waitForElement(client, { id: MENU });
      return (await client.run(MENUS, {}))[0].id;
    };
    const markOf = async (message: string) => {
      let marks: Mark[] = [];
      await expect.poll(async () => {
        await tick.sprint(server, 5);
        await frames(client, 3);
        marks = await client.run(MARKS, {});
        return marks.length;
      }, { timeout: 15_000, message }).toBeGreaterThan(0);
      return marks[0];
    };
    /** Photographs the mark, which must be drawn in the path's colour where its point shows. */
    const shoot = async (name: string, subject: string, mark: Mark) => {
      // Brings the mark into the middle of the view, where nothing of the view's own stands over it.
      await client.run(VIEW_FROM, { at: { x: mark.x, y: mark.y, z: mark.z }, distance: 26 });
      await settle();
      const [now] = await client.run(MARKS, {});
      expect(now?.screen, `${name}: its point shows on the screen`).toBeTruthy();
      await run.shot(client, name, { subject, worldState: { mark: now }, hard: true });
      const shot = picture(run.rel(`${name}.png`), SCALE);
      const around = box(now.screen!.x - 7, now.screen!.y - 7, 14, 14);
      const ink = share(shot, around, pathInk);
      run.note(`${name}.ink`, ink);
      expect(ink, `${name}: the marker is drawn where its point shows`).toBeGreaterThan(0.04);
      return now;
    };

    // The drop pod launcher marks where its pod lands: on the ground below the platform.
    const launcher = stations.drop_pod_launcher;
    await select(launcher);
    const landing = await markOf("the launcher marks its landing");
    expect(landing.y, "the pod lands on the ground under the platform").toBeLessThan(launcher.y - 4);
    expect(Math.hypot(landing.x - launcher.x - 0.5, landing.z - launcher.z - 0.5), "straight down").toBeLessThan(4);
    await shoot("drop-landing", "Drop pod launcher selected: its landing marked on the ground below", landing);

    // The bomb rack marks where its bombs fall.
    const rack = stations.bomb_bay;
    await select(rack);
    const impact = await markOf("the bomb rack marks its impact");
    expect(impact.y, "the bombs fall to the ground under the platform").toBeLessThan(rack.y - 4);
    await shoot("bomb-impact", "Bomb rack selected: where its bombs would fall", impact);

    // The winch marks where its basket hangs.
    const winch = stations.winch;
    await select(winch);
    const basket = await markOf("the winch marks its basket");
    expect(basket.y, "the basket hangs under the drum").toBeLessThan(winch.y + 0.5);
    await shoot("winch-basket", "Winch selected: where its basket hangs", basket);

    // The gun deck's card picks a point on the ground; the gun's aim is then marked there.
    const director = stations.gun_deck;
    const station = await select(director);
    await settle();
    await waitForElement(client, { id: "folkways.card.target.aim" });
    await run.shot(client, "gun-card", { subject: "Gun director selected: its card with the ground pick for its aim",
      worldState: { facility: "gun_deck" }, hard: true });
    await clickElement(client, { id: "folkways.card.target.aim" });
    // A spot on the open ground off the gun's muzzle, far enough out for its barrel to bear on it, where the pointer
    // is over neither the platform nor the menu.
    const out = { x: 0, z: -1 };
    const bore = (await client.run(MARKS, {}))[0];
    expect(bore, "the assembled gun marks where a shot would land").toBeTruthy();
    expect(Math.abs(bore.y - origin.y), "the level bore's shot falls to the ground").toBeLessThan(0.1);
    await client.run(VIEW_FROM, { at: { x: director.x + out.x * 20, y: origin.y, z: director.z + out.z * 20 }, distance: 48 });
    await settle();
    const menu = (await panelElements(client)).find(element => element.id === MENU && element.visible);
    let ground: Vec | undefined;
    let aimAt: { x: number; y: number } | undefined;
    for (const [along, across] of [[36, 0], [32, 6], [32, -6], [40, 4], [28, 0]]) {
      const spot = { x: director.x + out.x * along + (out.x === 0 ? across : 0) + 0.5, y: origin.y,
        z: director.z + out.z * along + (out.z === 0 ? across : 0) + 0.5 };
      const pixel = await client.run(PROJECT_POINT, { at: spot });
      const onScreen = pixel.x > 20 && pixel.x < 620 && pixel.y > 60 && pixel.y < 340;
      const underMenu = menu && pixel.x > menu.x - 8 && pixel.x < menu.x + menu.width + 8 && pixel.y > menu.y - 8
        && pixel.y < menu.y + menu.height + 8;
      const ray = await client.run(GROUND_UNDER, { x: pixel.x, y: pixel.y });
      if (onScreen && !underMenu && ray && Math.abs(ray.y - origin.y) < 1.5) {
        ground = spot;
        aimAt = pixel;
        break;
      }
    }
    expect(ground, "some open ground beside the platform is on the screen").toBeTruthy();
    await input.move(client, { x: Math.round(aimAt!.x), y: Math.round(aimAt!.y) });
    await frames(client, 6);
    await run.shot(client, "gun-picking", { subject: "Picking the gun's aim on the ground: the pointer over the spot",
      worldState: { facility: "gun_deck", picking: ground }, hard: true });
    await input.click(client, { x: Math.round(aimAt!.x), y: Math.round(aimAt!.y) }, { button: "left" });
    run.note("gun-readings", await server.run(GUN_READINGS, director));
    // The mark follows the bore while the gunner takes the seat and turns the cranks.
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      const mark = await markOf("the gun keeps marking where a shot would land");
      return Math.hypot(mark.x - ground!.x, mark.z - ground!.z);
    }, { timeout: 60_000, message: "the aim is where the ground was picked" }).toBeLessThan(2.5);
    const aim = await markOf("the laid gun marks its aim");
    const miss = Math.hypot(aim.x - ground!.x, aim.z - ground!.z);
    run.note("aim-miss", miss);
    expect(miss, "the aim stays where the ground was picked").toBeLessThan(2.5);
    await shoot("gun-aim", "Gun director selected: its aim marked on the picked ground", aim);
    expect((await client.run(MENUS, {})).some(menu => menu.id === station),
      "the gun's menu stays open even when the director is off screen").toBe(true);
    run.expectTaken(["drop-landing", "bomb-impact", "winch-basket", "gun-card", "gun-picking", "gun-aim"]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

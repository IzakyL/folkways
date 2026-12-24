import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, tick } from "@izakyl/blockwright-minecraft";
import { waitForElement } from "../ldlib2";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { box, picture, share } from "../shared/capture/pixels";
import { CONFIG_PATH, VisualRun } from "../shared/capture/visual-kit";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { foundBookColony, layFloor, openRtsTool } from "../shared/combat/overhead";
import { VIEW_FROM } from "../shared/combat/readings";
import { RESIZE, type Vec } from "../shared/combat/rts-fixtures";
import { LAUNCH_TUBE } from "../shared/combat/stations";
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

test("the selected launch tube marks where its pod will land", async ({}, testInfo) => {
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
    const launcher = await server.run(LAUNCH_TUBE, { x: origin.x + 16, y: origin.y + 10, z: origin.z - 20, colony });
    run.note("launcher", launcher);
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
    };

    // The drop pod launcher marks where its pod lands: on the ground below the platform.
    await select(launcher);
    const landing = await markOf("the launcher marks its landing");
    expect(landing.y, "the pod lands on the ground under the platform").toBeLessThan(launcher.y - 4);
    expect(Math.hypot(landing.x - launcher.x - 0.5, landing.z - launcher.z - 0.5), "straight down").toBeLessThan(4);
    await shoot("drop-landing", "Drop pod launcher selected: its landing marked on the ground below", landing);

    run.expectTaken(["drop-landing"]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

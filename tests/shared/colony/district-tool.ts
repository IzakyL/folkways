import { java } from "../../platforms/java";
import { target, usesValueInput } from "../harness/platform";
import { defineTask, input, javaTask, screen, type MinecraftClient } from "@izakyl/blockwright-minecraft";
import { frames } from "../harness/bw-helpers";
import type { Vec } from "./colony-founding";

// The district tool of the view from above, driven as a player would: its buttons read and pressed by their labels,
// the camera set down over known ground, and what the colony then holds read back on the server.

/** The view from above set down over a spot, turned and tilted, so clicks land on cells known beforehand. */
export const DISTRICT_CAMERA = defineTask<{ at: Vec; yaw: number; pitch: number; distance: number }, boolean>({
  name: "folkways.districts.camera", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.Overhead", "net.minecraft.world.phys.Vec3"],
    body: `
var args = Args.of(ctx);
var at = args.vec3("at");
float yaw = (float) args.number("yaw");
float pitch = (float) args.number("pitch");
var eye = at.subtract(Vec3.directionFromRotation(pitch, yaw).scale(args.number("distance")));
var place = Overhead.class.getDeclaredMethod("place", Vec3.class, float.class, float.class);
place.setAccessible(true);
place.invoke(null, eye, yaw, pitch);
return true;
`,
  }),
});

/** Where world points stand on the screen, in the GUI's scaled pixels, as the camera now sees them. */
export const DISTRICT_PROJECT = defineTask<{ points: number[] },
  { width: number; height: number; at: { x: number; y: number }[] }>({
  name: "folkways.districts.project", side: "client",
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "net.minecraft.world.phys.Vec3"],
    body: `
var minecraft = Minecraft.getInstance();
var camera = minecraft.gameRenderer.${target().version === "26.4.1" ? "mainCamera" : "getMainCamera"}();
var window = minecraft.getWindow();
double half = Math.tan(Math.toRadians(minecraft.options.fov().get()) / 2.0D);
double wide = half * window.getScreenWidth() / window.getScreenHeight();
var look = new Vec3(camera.${usesValueInput() ? "forwardVector" : "getLookVector"}());
var left = new Vec3(camera.${usesValueInput() ? "leftVector" : "getLeftVector"}());
var up = new Vec3(camera.${usesValueInput() ? "upVector" : "getUpVector"}());
var at = new ArrayList<Object>();
var flat = Args.of(ctx).list("points");
for (int i = 0; i + 2 < flat.size(); i += 3) {
    var to = new Vec3(((Number) flat.get(i)).doubleValue(), ((Number) flat.get(i + 1)).doubleValue(),
        ((Number) flat.get(i + 2)).doubleValue()).subtract(camera.${usesValueInput() ? "position" : "getPosition"}());
    double depth = to.dot(look);
    double across = -to.dot(left) / depth / wide;
    double rise = to.dot(up) / depth / half;
    at.add(Map.of("x", (across + 1.0D) / 2.0D * window.getGuiScaledWidth(),
        "y", (1.0D - rise) / 2.0D * window.getGuiScaledHeight()));
}
return Map.of("width", window.getGuiScaledWidth(), "height", window.getGuiScaledHeight(), "at", at);
`,
  }),
});

/** The brush and line width the tool now paints with. */
export const DISTRICT_BRUSH = defineTask<void, { brush: number; width: number }>({
  name: "folkways.districts.brush", side: "client",
  source: javaTask({
    body: `
var type = Class.forName("io.github.izakyl.folkways.core.build.district.client.DistrictTool");
var field = type.getDeclaredField("TOOL");
field.setAccessible(true);
var tool = field.get(null);
var brush = type.getDeclaredMethod("brush");
brush.setAccessible(true);
var width = type.getDeclaredMethod("width");
width.setAccessible(true);
return Map.of("brush", brush.invoke(tool), "width", width.invoke(tool));
`,
  }),
});

export interface HeldDistrict {
  id: string;
  kind: string;
  /** Each painted column, as "x,z". */
  columns: string[];
  /** Blocks other than the floor's grass on its columns, from the floor up to `above` blocks over it. */
  built: number;
  /** Planned lots with a role, and those completed in the world. */
  lots: number;
  buildings: number;
  houses: number;
}

/** The districts of the colony the player acts for, with what stands on their ground. */
export const HELD_DISTRICTS = defineTask<{ player: string; floor: number; above: number }, HeldDistrict[]>({
  name: "folkways.districts.held", side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.Buildings",
      "io.github.izakyl.folkways.core.build.DistrictGrowth",
      "io.github.izakyl.folkways.core.build.district.Districts",
      "io.github.izakyl.folkways.core.colony.charter.CurrentColony",
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.level.block.Blocks",
    ],
    body: `
var args = Args.of(ctx);
var player = ctx.server().getPlayerList().getPlayerByName(args.string("player"));
if (player == null) {
    throw Fail.notFound("no online player named " + args.string("player"));
}
var colony = CurrentColony.of(player).orElseThrow(() -> Fail.notFound("the player acts for no colony"));
var level = player.${usesValueInput() ? "level" : "serverLevel"}();
int floor = (int) args.number("floor");
int above = (int) args.number("above");
var out = new ArrayList<Object>();
for (var district : Districts.all(colony)) {
    var columns = new ArrayList<Object>();
    int built = 0;
    for (var cell : district.floorCells()) {
        columns.add(cell.x() + "," + cell.z());
        // The floor itself counts once something other than its grass is laid in it, as a street is.
        for (int y = floor - 1; y < floor + above; y++) {
            var state = level.getBlockState(new BlockPos(cell.x(), y, cell.z()));
            if (!state.isAir() && !state.is(Blocks.GRASS_BLOCK)) {
                built++;
            }
        }
    }
    var lotKeys = district.plan().lots().stream().filter(lot -> !lot.role().isEmpty())
        .map(DistrictGrowth::lotKey).collect(java.util.stream.Collectors.toSet());
    var buildingsOnLots = Buildings.all(colony).stream()
        .filter(building -> building.settings().${java.tagString("district:id")}.equals(district.id().toString()))
        .filter(building -> lotKeys.contains(building.settings().${java.tagString("district:lot")}))
        .filter(building -> building.cells().stream().anyMatch(at -> at.getY() >= floor
            && !level.getBlockState(at).isAir()))
        .toList();
    long houses = buildingsOnLots.stream().filter(building -> {
        String role = building.settings().${java.tagString("district:role")};
        return role.equals("home") || role.equals("small_home");
    }).count();
    out.add(Map.of("id", district.id().toString(), "kind", district.kind().toString(), "columns", columns,
        "built", built, "lots", lotKeys.size(), "buildings", buildingsOnLots.size(), "houses", houses));
}
return out;
`,
  }),
});

/** The labels of the view's buttons now shown. */
export async function buttonLabels(client: MinecraftClient): Promise<string[]> {
  return (await screen.widgets(client)).map((widget: any) => String(widget.label ?? ""));
}

/**
 * Presses one of the tool's buttons by its label. The layers down the right edge share some names with tools, so
 * the leftmost button of that name is the one pressed.
 */
export async function pressButton(client: MinecraftClient, label: string) {
  const found = (await screen.widgets(client)).filter((widget: any) => widget.label === label);
  if (found.length === 0) {
    throw new Error(`no button labelled ${label}`);
  }
  const button = found.reduce((left: any, one: any) => one.x < left.x ? one : left);
  await input.click(client, { x: Math.round(button.x + button.width / 2), y: Math.round(button.y + button.height / 2) });
  await frames(client, 3);
}

/** Ctrl and the wheel over the ground: each notch grows the brush, or the line, by a cell on each side. */
export async function wheelBrush(client: MinecraftClient, at: { x: number; y: number }, notches: number) {
  await input.scroll(client, { at, yOffset: Math.sign(notches), count: Math.abs(notches), modifiers: ["ctrl"] });
  await frames(client, 2);
}

/** Paint a broad, single residential stroke, with enough room for full-size home lots on either side of a street. */
export async function paintResidentialBlock(client: MinecraftClient, centre: Vec) {
  await client.run(DISTRICT_CAMERA, { at: centre, yaw: 0, pitch: 75, distance: 72 });
  await frames(client, 5);
  const projected = await client.run(DISTRICT_PROJECT, { points: [
    centre.x - 12, centre.y, centre.z - 12,
    centre.x + 12, centre.y, centre.z - 12,
    centre.x + 12, centre.y, centre.z + 12,
    centre.x - 12, centre.y, centre.z + 12,
    centre.x - 12, centre.y, centre.z - 12,
  ] });
  const points = projected.at.map(point => ({ x: Math.round(point.x), y: Math.round(point.y) }));
  const brush = (await client.run(DISTRICT_BRUSH, undefined)).brush;
  await wheelBrush(client, points[0], (31 - brush) / 2);
  await input.move(client, points[0]);
  await frames(client, 2);
  await input.button(client, { button: "left", action: "press" });
  for (const point of points.slice(1)) {
    await input.move(client, point);
    await frames(client, 3);
  }
  await input.button(client, { button: "left", action: "release" });
}

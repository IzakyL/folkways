import { combat } from "../../platforms/combat";
import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";
import type { Vec } from "./rts-fixtures";

export type Mark = { id: string; name: string; edge: boolean; controls: boolean; open: boolean; hidden: boolean; x: number;
  y: number };
export type Menu = { id: string; title: string; displayed: boolean; left: number; top: number; right: number; bottom: number };

/** Names of the five free levers and the four the pumphouse holds, as SET_UP lays them out. */
export const FREE = ["Port", "Left", "Gearbox", "Right", "Starboard"];
export const HOUSED = ["Pump 1", "Pump 2", "Pump 3", "Pump 4"];

// Five levers in a row, and four inside a finished building, each a facility whose control side reads its lever.
export const SET_UP = defineTask<Vec & { colony: string }, boolean>({
  name: "folkways.overhead-readings.set-up", side: "server",
  source: javaTask({
    imports: ["net.minecraft.server.MinecraftServer", "net.minecraft.core.BlockPos", "net.minecraft.core.Direction",
      "net.minecraft.nbt.CompoundTag", "net.minecraft.world.level.block.Blocks",
      "net.minecraft.world.level.block.LeverBlock", "net.minecraft.world.level.block.state.properties.AttachFace",
      "io.github.izakyl.folkways.core.build.Building", "io.github.izakyl.folkways.core.build.Buildings",
      "io.github.izakyl.folkways.core.build.Marks", "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.facility.api.DefinedFacilities",
      "io.github.izakyl.folkways.core.world.api.WorldPos"],
    body: `
var args = Args.of(ctx);
var server = (MinecraftServer) ctx.server();
var level = server.overworld();
var colony = Colonies.of(server, UUID.fromString(args.string("colony"))).orElseThrow();
var facilities = DefinedFacilities.of(colony).orElseThrow();
int x = (int) args.integer("x"), y = (int) args.integer("y"), z = (int) args.integer("z");
var lever = Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR);
var sites = new LinkedHashMap<String, BlockPos>();
var free = List.of("Port", "Left", "Gearbox", "Right", "Starboard");
for (int side = -2; side <= 2; side++) {
  sites.put(free.get(side + 2), new BlockPos(x + side, y, z));
}
var housed = new ArrayList<BlockPos>();
for (int at = 0; at < 4; at++) {
  var pos = new BlockPos(x - 6 + at % 2 * 2, y, z + 6 + at / 2 * 2);
  sites.put("Pump " + (at + 1), pos);
  housed.add(pos);
}
var cells = new ArrayList<BlockPos>();
for (int dx = -1; dx <= 3; dx++) for (int dz = -1; dz <= 3; dz++) {
  cells.add(new BlockPos(x - 6 + dx, y, z + 6 + dz));
}
Buildings.completed(colony, new Building(UUID.randomUUID(), "pattern:folkways_core:test/pumphouse", new CompoundTag(),
  "Pumphouse", WorldPos.of(level, new BlockPos(x - 7, y, z + 5)), Direction.NORTH, cells, Marks.EMPTY,
  level.getGameTime()));
for (var entry : sites.entrySet()) {
  var pos = entry.getValue();
  level.setBlockAndUpdate(pos, lever);
  var data = Map.of(
    "name", entry.getKey(),
    "extent", Map.of("elements", List.of(Map.of("space", Map.of("dimension", level.dimension().${combat.dimensionId}.toString()),
      "min", List.of(pos.getX(), y, pos.getZ()), "max", List.of(pos.getX(), y, pos.getZ())))),
    "controls", Map.of("lever", Map.of("part", "lever", "offset", List.of(0, 0, 0))),
    "parameters", Map.of("gear", "low"),
    "ui", Map.of("card", Map.of("control", List.of(Map.of("readout", "lever", "as", "light", "label", "Running"),
      Map.of("choice", "gear", "label", "Gear", "icon", "minecraft:repeater", "options", List.of("low", "high"),
        "labels", List.of("Low", "High"))))));
  var problems = facilities.apply(facilities.preview(entry.getKey(), Optional.of(data)));
  if (!problems.isEmpty()) {
    throw new IllegalStateException(problems.toString());
  }
}
return true;`,
  }),
});

export const MARKS = defineTask<Record<string, never>, Mark[]>({
  name: "folkways.overhead-menus.marks", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.ControlMarks",
      "io.github.izakyl.folkways.core.command.combat.net.ClientUnits"],
    body: `
var out = new ArrayList<Object>();
for (var mark : ControlMarks.shown()) {
  var row = new HashMap<String, Object>();
  row.put("id", mark.id().toString());
  row.put("name", ClientUnits.unit(mark.id()).map(unit -> unit.name().getString()).orElse(""));
  row.put("edge", mark.edge()); row.put("controls", mark.controls()); row.put("open", mark.open());
  row.put("hidden", mark.hidden()); row.put("x", mark.x()); row.put("y", mark.y());
  out.add(row);
}
return out;`,
  }),
});

export const MENUS = defineTask<Record<string, never>, Menu[]>({
  name: "folkways.overhead-menus.menus", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.ControlMenus"],
    body: `
var out = new ArrayList<Object>();
for (var menu : ControlMenus.shown()) {
  var row = new HashMap<String, Object>();
  row.put("id", menu.id().toString()); row.put("title", menu.title()); row.put("displayed", menu.displayed());
  row.put("left", menu.left()); row.put("top", menu.top()); row.put("right", menu.right());
  row.put("bottom", menu.bottom());
  out.add(row);
}
return out;`,
  }),
});

/**
 * A crowd of levers a block apart, `columns` to a row from the corner at x, z, each a facility reading its lever,
 * named the prefix and its number from 1.
 */
export const PLACE_LEVERS = defineTask<Vec & { colony: string; count: number; columns: number; prefix: string }, boolean>({
  name: "folkways.readings.place-levers", side: "server",
  source: javaTask({
    imports: ["net.minecraft.server.MinecraftServer", "net.minecraft.core.BlockPos",
      "net.minecraft.world.level.block.Blocks", "net.minecraft.world.level.block.LeverBlock",
      "net.minecraft.world.level.block.state.properties.AttachFace",
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.facility.api.DefinedFacilities"],
    body: `
var args = Args.of(ctx);
var server = (MinecraftServer) ctx.server();
var level = server.overworld();
var colony = Colonies.of(server, UUID.fromString(args.string("colony"))).orElseThrow();
var facilities = DefinedFacilities.of(colony).orElseThrow();
var lever = Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR);
int columns = (int) args.integer("columns");
for (int at = 0; at < (int) args.integer("count"); at++) {
  var name = args.string("prefix") + " " + (at + 1);
  var pos = new BlockPos((int) args.integer("x") + at % columns, (int) args.integer("y"),
    (int) args.integer("z") + at / columns);
  level.setBlockAndUpdate(pos, lever);
  var data = Map.of(
    "name", name,
    "extent", Map.of("elements", List.of(Map.of("space", Map.of("dimension", level.dimension().${combat.dimensionId}.toString()),
      "min", List.of(pos.getX(), pos.getY(), pos.getZ()), "max", List.of(pos.getX(), pos.getY(), pos.getZ())))),
    "controls", Map.of("lever", Map.of("part", "lever", "offset", List.of(0, 0, 0))),
    "ui", Map.of("card", Map.of("control", List.of(Map.of("readout", "lever", "as", "light", "label", "Running")))));
  var problems = facilities.apply(facilities.preview(name, Optional.of(data)));
  if (!problems.isEmpty()) {
    throw new IllegalStateException(problems.toString());
  }
}
return true;`,
  }),
});

/** Looks at a spot from a given distance without turning the camera. */
export const VIEW_FROM = defineTask<{ at: Vec; distance: number }, number>({
  name: "folkways.readings.view-from", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.Overhead", "net.minecraft.world.phys.Vec3",
      "net.minecraft.world.entity.Entity"],
    body: `
var a = Args.of(ctx);
var at = a.vec3("at");
Overhead.lookAt(at);
var eyeField = Overhead.class.getDeclaredField("eye");
eyeField.setAccessible(true);
var eye = (Entity) eyeField.get(null);
var place = Overhead.class.getDeclaredMethod("place", Vec3.class, float.class, float.class);
place.setAccessible(true);
place.invoke(null, at.subtract(eye.getLookAngle().scale(a.number("distance"))), eye.getYRot(), eye.getXRot());
return eye.position().distanceTo(at);`,
  }),
});

/** Zooms out past the camera's reach, where the lens flattens the view, and answers where a point then shows. */
export const FLATTEN = defineTask<{ zoom: number; at: Vec }, { stretched: boolean; x: number; y: number }>({
  name: "folkways.readings.flatten", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.Overhead", "net.minecraft.client.Minecraft"],
    body: `
var a = Args.of(ctx);
var mc = Minecraft.getInstance();
var zoomTo = Overhead.class.getDeclaredMethod("zoomTo", double.class);
zoomTo.setAccessible(true);
zoomTo.invoke(null, a.number("zoom"));
var pixel = Overhead.projection(mc).point(a.vec3("at")).orElseThrow();
return Map.of("stretched", Overhead.lens(mc).isPresent(), "x", pixel.x(), "y", pixel.y());`,
  }),
});

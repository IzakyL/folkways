import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";

// Server and client tasks the sortie take uses to drive the rooms aboard: the same controls the cards write,
// the squad's orders, and the camera framing of the view from above.

const ROOM_IMPORTS = [
  "io.github.izakyl.folkways.core.build.Buildings",
  "io.github.izakyl.folkways.core.colony.api.Colonies",
  "io.github.izakyl.folkways.core.facility.api.Controls",
  "io.github.izakyl.folkways.core.world.api.WorldPos",
  "io.github.izakyl.folkways.core.world.api.WorldSpaces",
  "net.minecraft.core.BlockPos",
];

// The station's cell: the rooms' building lists each label's cells, taken west to east.
const STATION = `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var ship = WorldSpaces.frame(level, UUID.fromString(args.string("structure"))).orElseThrow();
var building = Buildings.all(colony).stream().filter(b -> b.source().equals("blueprint:sky_rooms")).findFirst().orElseThrow();
var cells = new ArrayList<>(building.marks().cells().get("label:" + args.string("label")));
cells.sort(Comparator.comparingInt(BlockPos::getX));
var at = WorldPos.of(level, ship.storage(cells.get((int) args.integer("index"))));
var signal = Controls.signal(level, at, args.string("part")).orElseThrow();
`;

export type Station = { colony: string; structure: string; label: string; index: number; part: string };

/** Writes a station's control as its card would: a pulse, or a world point for a target. */
export const SIGNAL = defineTask<Station & { value?: number[] }, string>({
  name: "folkways.promo.sortie-signal", side: "server",
  source: javaTask({
    imports: [...ROOM_IMPORTS, "io.github.izakyl.folkways.core.facility.api.control.Value"],
    body: STATION + `
var point = args.value("value");
Value value = point == null ? Value.PULSE : Value.of(((Number) ((List<?>) point).get(0)).doubleValue(),
    ((Number) ((List<?>) point).get(1)).doubleValue(), ((Number) ((List<?>) point).get(2)).doubleValue());
return signal.write(level, null, value).toString();`,
  }),
});

/** A station's readings as text, keyed by name. */
export const READ = defineTask<Station, Record<string, string>>({
  name: "folkways.promo.sortie-read", side: "server",
  source: javaTask({
    imports: ROOM_IMPORTS,
    body: STATION + `
var out = new TreeMap<String, Object>();
if (signal instanceof io.github.izakyl.folkways.core.facility.api.control.Control control) {
    for (var entry : control.readings().entrySet()) out.put(entry.getKey(), String.valueOf(entry.getValue().read(level).orElse(null)));
}
return out;`,
  }),
});

/**
 * Moves the hull between shots, or hands it to the helm. With the helm off, the flight listener eases the hull to
 * the given point at its cinematic height.
 */
export const STEER = defineTask<{ structure: string; x?: number; z?: number; helm?: boolean; height?: number },
  { x: number; y: number; z: number }>({
  name: "folkways.promo.sortie-steer", side: "server",
  source: javaTask({ body: `
var args = Args.of(ctx);
var ship = (dev.ryanhcode.sable.sublevel.ServerSubLevel) dev.ryanhcode.sable.api.sublevel.SubLevelContainer
    .getContainer(ctx.server().overworld()).getSubLevel(UUID.fromString(args.string("structure")));
var tag = ship.getUserDataTag();
if (args.value("x") != null) {
    tag.putDouble("filmGoX", args.number("x"));
    tag.putDouble("filmGoZ", args.number("z"));
}
if (args.value("helm") != null) tag.putBoolean("helmFlight", Boolean.TRUE.equals(args.value("helm")));
if (args.value("height") != null) tag.putDouble("filmHeight", args.number("height"));
var p = ship.logicalPose().position();
return Map.of("x", p.x(), "y", p.y(), "z", p.z());` }),
});

/** The squad's members: where they stand, what they carry and their health. */
export const SQUAD_STATE = defineTask<{ colony: string }, { id: string; x: number; y: number; z: number;
  riding: boolean; pack: string[]; health: number }[]>({
  name: "folkways.promo.sortie-squad-state", side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.command.combat.group.UnitGroups"],
    body: `
var level = ctx.server().overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(Args.of(ctx).string("colony"))).orElseThrow();
var groups = UnitGroups.of(colony);
var out = new ArrayList<Object>();
for (var resident : colony.residents()) {
    var entity = level.getEntity(resident.id());
    if (entity == null || groups.ofResident(resident.id()).isEmpty()) continue;
    var body = io.github.izakyl.folkways.core.resident.api.Bodies.of(entity).orElseThrow();
    var pack = new ArrayList<String>();
    for (int i = 0; i < body.pack().getContainerSize(); i++) {
        var stack = body.pack().getItem(i);
        if (!stack.isEmpty()) pack.add(stack.getCount() + "x" + stack.getItem());
    }
    out.add(Map.of("id", resident.id().toString(), "x", entity.getX(), "y", entity.getY(), "z", entity.getZ(),
        "riding", entity.isPassenger(), "pack", pack,
        "health", ((net.minecraft.world.entity.LivingEntity) entity).getHealth()));
}
return out;`,
  }),
});

/** Loot takes two opposite XYZ corners. Move and attack-move take XZ ground points. */
export const SQUAD_ORDER = defineTask<{ colony: string; op: "stop" | "loot" | "move" | "attack"; points?: number[][] }, boolean>({
  name: "folkways.promo.sortie-squad-order", side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.command.combat.group.UnitGroups",
      "io.github.izakyl.folkways.core.world.api.WorldPos", "net.minecraft.core.BlockPos"],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var groups = UnitGroups.of(colony);
var bodies = new ArrayList<io.github.izakyl.folkways.core.resident.api.Body>();
for (var resident : colony.residents()) {
    var entity = level.getEntity(resident.id());
    if (entity != null && groups.ofResident(resident.id()).isPresent()) {
        bodies.add(io.github.izakyl.folkways.core.resident.api.Bodies.of(entity).orElseThrow());
    }
}
var op = args.string("op");
if (op.equals("stop")) return groups.stopSelection(bodies) != null;
if (op.equals("loot")) {
    var corners = new ArrayList<BlockPos>();
    for (var raw : args.list("points")) {
        var p = (List<?>) raw;
        corners.add(new BlockPos(((Number) p.get(0)).intValue(), ((Number) p.get(1)).intValue(),
            ((Number) p.get(2)).intValue()));
    }
    return groups.lootSelection(bodies, corners.get(0), corners.get(1)) != null;
}
var points = new ArrayList<WorldPos>();
for (var raw : args.list("points")) {
    var p = (List<?>) raw;
    int x = ((Number) p.get(0)).intValue(), z = ((Number) p.get(1)).intValue();
    points.add(WorldPos.of(level, new BlockPos(x, level.getHeight(
        net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z)));
}
return groups.commandSelectionPoints(bodies, points, -1, op.equals("attack"));`,
  }),
});

/** The pods docked in the drop tubes, west to east. */
export const PODS = defineTask<{ colony: string; structure: string }, (string | null)[]>({
  name: "folkways.promo.sortie-pods", side: "server",
  source: javaTask({
    imports: [...ROOM_IMPORTS, "io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity"],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var ship = WorldSpaces.frame(level, UUID.fromString(args.string("structure"))).orElseThrow();
var building = Buildings.all(colony).stream().filter(b -> b.source().equals("blueprint:sky_rooms")).findFirst().orElseThrow();
var tubes = new ArrayList<>(building.marks().cells().get("label:drop_pod_launcher"));
tubes.sort(Comparator.comparingInt(BlockPos::getX));
var out = new ArrayList<Object>();
for (var tube : tubes) {
    var gate = (LauncherBlockEntity) level.getBlockEntity(ship.storage(tube));
    out.add(gate.pod().map(pod -> pod.getUUID().toString()).orElse(null));
}
return out;`,
  }),
});

/** Whether each block still stands, by its id. */
export const BLOCKS = defineTask<{ at: number[][] }, string[]>({
  name: "folkways.promo.sortie-blocks", side: "server",
  source: javaTask({ body: `
var level = ctx.server().overworld();
var out = new ArrayList<String>();
for (var raw : Args.of(ctx).list("at")) {
    var p = (List<?>) raw;
    var state = level.getBlockState(new net.minecraft.core.BlockPos(((Number) p.get(0)).intValue(),
        ((Number) p.get(1)).intValue(), ((Number) p.get(2)).intValue()));
    out.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
}
return out;` }),
});

/** Puts the overhead camera at a point and angle; the view from above keeps it until the player pans. */
export const FRAME = defineTask<{ x: number; y: number; z: number; yaw: number; pitch: number }, boolean>({
  name: "folkways.promo.sortie-frame", side: "client",
  source: javaTask({ body: `
var mc = net.minecraft.client.Minecraft.getInstance();
var eye = mc.getCameraEntity();
if (eye == mc.player) throw new IllegalStateException("No overhead camera");
var args = Args.of(ctx);
eye.moveTo(args.number("x"), args.number("y"), args.number("z"), (float) args.number("yaw"), (float) args.number("pitch"));
eye.setOldPosAndRot();
return true;` }),
});

/** Selects a facility in the control mode, as the book's "show" does; false until the client knows the station. */
export const COMMAND = defineTask<{ facility: string }, boolean>({
  name: "folkways.promo.sortie-command", side: "client",
  source: javaTask({ body: `
return io.github.izakyl.folkways.core.front.api.ui.Dock.command(UUID.fromString(Args.of(ctx).string("facility")));` }),
});

/** Selects residents in the control mode, as a box drag over them would. */
export const PICK = defineTask<{ residents: string[] }, number>({
  name: "folkways.promo.sortie-pick", side: "client",
  source: javaTask({ body: `
var field = Class.forName("io.github.izakyl.folkways.core.command.client.RtsClient").getDeclaredField("CONTROLLER");
field.setAccessible(true);
var controller = field.get(null);
var ids = new HashSet<UUID>();
for (var raw : Args.of(ctx).list("residents")) ids.add(UUID.fromString((String) raw));
var select = controller.getClass().getMethod("selectResidents", Set.class);
select.setAccessible(true);
select.invoke(controller, ids);
var selected = controller.getClass().getMethod("selectedResidents");
selected.setAccessible(true);
return ((Set<?>) selected.invoke(controller)).size();` }),
});

/** Lets the player drop out of flight, so standing on the deck puts them in the ship's realm. */
export const LAND = defineTask<{ player: string }, boolean>({
  name: "folkways.promo.sortie-land", side: "server",
  source: javaTask({ body: `
var player = ctx.server().getPlayerList().getPlayerByName(Args.of(ctx).string("player"));
player.getAbilities().flying = false;
player.onUpdateAbilities();
return true;` }),
});

/** The highest ground or canopy among the given x, z columns, for keeping cameras clear of the terrain. */
export const GROUND = defineTask<{ at: number[][] }, number>({
  name: "folkways.promo.sortie-ground", side: "server",
  source: javaTask({ body: `
var level = ctx.server().overworld();
int top = level.getMinBuildHeight();
for (var raw : Args.of(ctx).list("at")) {
    var p = (List<?>) raw;
    int x = (int) Math.floor(((Number) p.get(0)).doubleValue()), z = (int) Math.floor(((Number) p.get(1)).doubleValue());
    top = Math.max(top, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z));
}
return top;` }),
});


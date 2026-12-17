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


/** Check the walk to the landing site before the basket obstructs the ground. */
export const LANDING = defineTask<{ ids: string[]; sites: number[][] }, number>({
  name: "folkways.promo.sortie-landing", side: "server",
  source: javaTask({
    imports: ["net.minecraft.core.BlockPos", "net.minecraft.world.entity.Mob"],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var squad = new ArrayList<Mob>();
for (var raw : args.list("ids")) squad.add((Mob) level.getEntity(UUID.fromString((String) raw)));
int index = 0;
for (var raw : args.list("sites")) {
    var site = (List<?>) raw;
    var feet = new BlockPos(((Number) site.get(0)).intValue(), ((Number) site.get(1)).intValue(),
        ((Number) site.get(2)).intValue());
    if (squad.stream().allMatch(member -> {
        var path = member.getNavigation().createPath(java.util.Set.of(feet), 0);
        return path != null && path.canReach();
    })) return index;
    index++;
}
return -1;`,
  }),
});

/** The top of each column, as GROUND reads one. */
export const GROUNDS = defineTask<{ at: number[][] }, number[]>({
  name: "folkways.promo.sortie-grounds", side: "server",
  source: javaTask({ body: `
var level = ctx.server().overworld();
var out = new ArrayList<Integer>();
for (var raw : Args.of(ctx).list("at")) {
    var p = (List<?>) raw;
    int x = (int) Math.floor(((Number) p.get(0)).doubleValue()), z = (int) Math.floor(((Number) p.get(1)).doubleValue());
    out.add(level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z));
}
return out;` }),
});

export type View = { focus: { x: number; y: number; z: number }; distance: number; yaw: number; pitch: number };

type Point = { x: number; y: number; z: number };

/** The view from above's vertical field of view in the take, and its 1920 by 1080 frame. */
const FOV = 58;
const ASPECT = 16 / 9;

/**
 * The view at `yaw` and `pitch` that holds every point inside the frame, the points' projected box centred in
 * `window` (screen fractions, 0..1 from the top left) with the projection the game uses, so a shot can be framed
 * on what it is about rather than on a guess at a focus and a distance.
 */
export function fitView(points: Point[], yaw: number, pitch: number,
  window = { left: .08, right: .92, top: .1, bottom: .9 }): View {
  const rad = (d: number) => d * Math.PI / 180;
  const f = [-Math.sin(rad(yaw)) * Math.cos(rad(pitch)), -Math.sin(rad(pitch)), Math.cos(rad(yaw)) * Math.cos(rad(pitch))];
  const r = [-Math.cos(rad(yaw)), 0, -Math.sin(rad(yaw))];
  const u = [r[1] * f[2] - r[2] * f[1], r[2] * f[0] - r[0] * f[2], r[0] * f[1] - r[1] * f[0]];
  const dot = (a: number[], b: number[]) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
  const t = Math.tan(rad(FOV / 2));
  const pts = points.map(p => [p.x, p.y, p.z]);
  const centroid = [0, 1, 2].map(i => pts.reduce((s, p) => s + p[i], 0) / pts.length);
  let focus = centroid;
  let distance = 60;
  // Screen coordinates in -1..1, x to the right and y up, of every point for a focus and distance; null when a point
  // is too close or behind the eye.
  const screen = () => {
    const out: number[][] = [];
    for (const p of pts) {
      const v = p.map((c, i) => c - (focus[i] - f[i] * distance));
      const depth = dot(v, f);
      if (depth < 2) return null;
      out.push([dot(v, r) / (depth * t * ASPECT), dot(v, u) / (depth * t)]);
    }
    return out;
  };
  const want = { x: (window.left + window.right) - 1, y: 1 - (window.top + window.bottom),
    w: window.right - window.left, h: window.bottom - window.top };
  // Centres the points' box from the centroid for a distance and answers how much of the wanted window it fills.
  const fill = () => {
    focus = centroid;
    let span = Infinity;
    for (let i = 0; i < 40; i++) {
      const s = screen();
      if (!s) return Infinity;
      const xs = s.map(p => p[0]), ys = s.map(p => p[1]);
      const cx = (Math.min(...xs) + Math.max(...xs)) / 2, cy = (Math.min(...ys) + Math.max(...ys)) / 2;
      span = Math.max((Math.max(...xs) - Math.min(...xs)) / want.w, (Math.max(...ys) - Math.min(...ys)) / want.h) / 2;
      const dx = Math.max(-1, Math.min(1, cx - want.x)), dy = Math.max(-1, Math.min(1, cy - want.y));
      focus = focus.map((c, k) => c + (r[k] * dx * ASPECT + u[k] * dy) * t * distance * .7);
    }
    return span;
  };
  let near = 10, far = 400;
  for (let i = 0; i < 30; i++) {
    distance = (near + far) / 2;
    if (fill() > 1) near = distance;
    else far = distance;
  }
  distance = far;
  if (!Number.isFinite(fill())) throw new Error("No view holds the points");
  return { focus: { x: focus[0], y: focus[1], z: focus[2] }, distance, yaw, pitch };
}

/** The hull's corners about its pose: 90 blocks bow to stern, the gondola's keel to the envelope's crown. */
export function hullBox(at: Point): Point[] {
  const out: Point[] = [];
  for (const x of [-45, 45]) for (const y of [-13, 26]) for (const z of [-17, 17]) out.push({ x: at.x + x, y: at.y + y, z: at.z + z });
  return out;
}

/**
 * Eases the view from above to look at `focus` from `distance` blocks at the given angles over `seconds`, as a player
 * panning, wheeling and turning it would, set again each frame on the render thread. Returns at once. With no
 * `seconds` it stands there at once; with `read` it only answers. Answers where the view stood before.
 */
export const VIEW_GLIDE = defineTask<Partial<View> & { seconds?: number; read?: boolean }, View>({
  name: "folkways.promo.sortie-view-glide", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.client.Minecraft",
    "net.minecraft.world.phys.Vec3",
    "net.neoforged.bus.api.EventPriority",
    "net.neoforged.neoforge.common.NeoForge",
    "net.neoforged.neoforge.client.event.RenderFrameEvent",
    "io.github.izakyl.folkways.core.front.client.Overhead",
  ], body: `
var mc = Minecraft.getInstance();
var eye = mc.getCameraEntity();
if (eye == mc.player) throw new IllegalStateException("No overhead camera");
var args = Args.of(ctx);
var focusField = Overhead.class.getDeclaredField("focus");
focusField.setAccessible(true);
var place = Overhead.class.getDeclaredMethod("place", Vec3.class, float.class, float.class);
place.setAccessible(true);
var start = (Vec3) focusField.get(null);
if (start == null) start = eye.position().add(eye.getLookAngle().scale(20));
double startDistance = eye.position().distanceTo(start);
float startYaw = eye.getYRot(), startPitch = eye.getXRot();
var before = new LinkedHashMap<String, Object>();
before.put("focus", Map.of("x", start.x, "y", start.y, "z", start.z));
before.put("distance", startDistance); before.put("yaw", startYaw); before.put("pitch", startPitch);
if (Boolean.TRUE.equals(args.value("read"))) return before;
var f = (Map<?, ?>) args.value("focus");
var end = new Vec3(((Number) f.get("x")).doubleValue(), ((Number) f.get("y")).doubleValue(), ((Number) f.get("z")).doubleValue());
double distance = args.number("distance");
double yaw = args.number("yaw");
double pitch = args.number("pitch");
double turn = ((yaw - startYaw) % 360 + 540) % 360 - 180;
double seconds = args.value("seconds") == null ? 0 : args.number("seconds");
var from = start;
java.util.function.DoubleConsumer set = eased -> {
  var at = from.lerp(end, eased);
  float y = (float) (startYaw + turn * eased);
  float p = (float) (startPitch + (pitch - startPitch) * eased);
  double d = startDistance + (distance - startDistance) * eased;
  try {
    focusField.set(null, at);
    place.invoke(null, at.subtract(Vec3.directionFromRotation(p, y).scale(d)), y, p);
  } catch (Exception e) {
    throw new RuntimeException(e);
  }
};
if (seconds <= 0) {
  set.accept(1);
  return before;
}
long began = System.nanoTime();
boolean[] done = {false};
java.util.function.Consumer<RenderFrameEvent.Pre> step = event -> {
  if (done[0]) return;
  double t = Math.min(1, (System.nanoTime() - began) / 1e9 / seconds);
  set.accept(t * t * t * (t * (t * 6 - 15) + 10));
  if (t >= 1) done[0] = true;
};
NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderFrameEvent.Pre.class, step);
return before;
` }),
});

export type Mark = { id: string; edge: boolean; controls: boolean; open: boolean; hidden: boolean; x: number;
  y: number };

/** The marks the view from above set in control mode last frame, where they stood in GUI pixels. */
export const MARKS = defineTask<void, Mark[]>({
  name: "folkways.promo.sortie-marks", side: "client",
  source: javaTask({ imports: ["io.github.izakyl.folkways.core.front.client.ControlMarks"], body: `
var out = new ArrayList<Object>();
for (var mark : ControlMarks.shown()) {
  var row = new LinkedHashMap<String, Object>();
  row.put("id", mark.id().toString()); row.put("edge", mark.edge()); row.put("controls", mark.controls());
  row.put("open", mark.open()); row.put("hidden", mark.hidden()); row.put("x", mark.x()); row.put("y", mark.y());
  out.add(row);
}
return out;
` }),
});

export type Menu = { id: string; title: string; displayed: boolean; left: number; top: number; right: number;
  bottom: number };

/** The control menus open in the view from above, in the order they were opened, and where they stand. */
export const MENUS = defineTask<void, Menu[]>({
  name: "folkways.promo.sortie-menus", side: "client",
  source: javaTask({ imports: ["io.github.izakyl.folkways.core.front.client.ControlMenus"], body: `
var out = new ArrayList<Object>();
for (var menu : ControlMenus.shown()) {
  var row = new LinkedHashMap<String, Object>();
  row.put("id", menu.id().toString()); row.put("title", menu.title()); row.put("displayed", menu.displayed());
  row.put("left", menu.left()); row.put("top", menu.top()); row.put("right", menu.right()); row.put("bottom", menu.bottom());
  out.add(row);
}
return out;
` }),
});

const READ_COMMAND = `
var commandField = group.getClass().getDeclaredField("command");
commandField.setAccessible(true);
var command = commandField.get(group);`;

/**
 * The box a squad's loot order covers, as the server holds it, then the stop it is working, if any; empty when the
 * squad is not looting.
 */
export const LOOT_AREA = defineTask<{ colony: string; resident: string }, number[]>({
  name: "folkways.promo.sortie-loot-area", side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.command.combat.group.UnitGroups",
      "net.minecraft.world.level.levelgen.structure.BoundingBox"],
    body: `
var a = Args.of(ctx);
var colony = Colonies.of(ctx.server(), UUID.fromString(a.string("colony"))).orElseThrow();
var group = UnitGroups.of(colony).ofResident(UUID.fromString(a.string("resident"))).orElse(null);
if (group == null) return List.of();
${READ_COMMAND}
var field = command.getClass().getDeclaredField("loot");
field.setAccessible(true);
var loot = field.get(command);
if (loot == null) return List.of();
var area = loot.getClass().getDeclaredField("area");
area.setAccessible(true);
var box = (BoundingBox) area.get(loot);
var out = new ArrayList<Integer>(List.of(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()));
var stopField = loot.getClass().getDeclaredField("stop");
stopField.setAccessible(true);
var stop = (net.minecraft.core.BlockPos) stopField.get(loot);
if (stop != null) out.addAll(List.of(stop.getX(), stop.getY(), stop.getZ()));
return out;`,
  }),
});

/** Where the player and the squad stand: in the world or aboard which frame. */
export const REALMS = defineTask<{ player: string; colony: string }, Record<string, unknown>>({
  name: "folkways.promo.sortie-realms", side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.command.combat.group.UnitGroups",
      "io.github.izakyl.folkways.core.world.api.WorldSpaces"],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var player = ctx.server().getPlayerList().getPlayerByName(args.string("player"));
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var out = new LinkedHashMap<String, Object>();
out.put("player", WorldSpaces.at(player).realm().toString() + " @ " + player.position());
var groups = UnitGroups.of(colony);
var squad = new ArrayList<Object>();
for (var resident : colony.residents()) {
    var entity = level.getEntity(resident.id());
    if (entity == null || groups.ofResident(resident.id()).isEmpty()) continue;
    squad.add(WorldSpaces.at(entity).realm() + " riding " + (entity.getVehicle() == null ? "-" : entity.getVehicle().getType().toString()));
}
out.put("squad", squad);
return out;`,
  }),
});

/** Sets the GUI scale, as the video settings would, and lays the open screen out again. */
export const GUI_SCALE = defineTask<{ scale: number }, { width: number; height: number }>({
  name: "folkways.promo.sortie-gui-scale", side: "client",
  source: javaTask({ body: `
var mc = net.minecraft.client.Minecraft.getInstance();
mc.options.guiScale().set((int) Args.of(ctx).integer("scale"));
mc.resizeDisplay();
return Map.of("width", mc.getWindow().getGuiScaledWidth(), "height", mc.getWindow().getGuiScaledHeight());` }),
});

/**
 * A seat in the keel corridor, `cell` in deck coordinates from the hull's assembly corner: placed when `place`, and
 * the player sat in it, so the commander stays aboard however the hull moves.
 */
export const SEAT = defineTask<{ structure: string; origin: number[]; cell: number[]; player: string; place: boolean },
  { seated: boolean; at: number[] }>({
  name: "folkways.promo.sortie-seat", side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.world.api.WorldSpaces", "net.minecraft.core.BlockPos",
      "net.minecraft.core.registries.BuiltInRegistries", "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.phys.Vec3", "com.simibubi.create.content.contraptions.actors.seat.SeatBlock"],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var ship = WorldSpaces.frame(level, UUID.fromString(args.string("structure"))).orElseThrow();
var o = args.list("origin");
var c = args.list("cell");
var world = new BlockPos(((Number) o.get(0)).intValue(), ((Number) o.get(1)).intValue(), ((Number) o.get(2)).intValue());
var origin = BlockPos.containing(ship.toLocal(Vec3.atCenterOf(world)));
var pos = ship.storage(origin.offset(((Number) c.get(0)).intValue(), ((Number) c.get(1)).intValue(), ((Number) c.get(2)).intValue()));
if (Boolean.TRUE.equals(args.value("place"))) {
    level.setBlockAndUpdate(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:gray_seat")).defaultBlockState());
}
var player = ctx.server().getPlayerList().getPlayerByName(args.string("player"));
if (!player.isPassenger()) SeatBlock.sitDown(level, pos, player);
return Map.of("seated", player.isPassenger(), "at", List.of(pos.getX(), pos.getY(), pos.getZ()));`,
  }),
});

/** The given residents, whether or not they still belong to a squad: where they stand and their squad, if any. */
export const RIDERS = defineTask<{ colony: string; ids: string[] }, { id: string; x: number; y: number; z: number;
  alive: boolean; squad: string }[]>({
  name: "folkways.promo.sortie-riders", side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.command.combat.group.UnitGroups"],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var groups = UnitGroups.of(colony);
var out = new ArrayList<Object>();
for (var raw : args.list("ids")) {
    var id = UUID.fromString((String) raw);
    var entity = level.getEntity(id);
    if (entity == null) { out.add(Map.of("id", raw, "x", 0, "y", 0, "z", 0, "alive", false, "squad", "")); continue; }
    out.add(Map.of("id", raw, "x", entity.getX(), "y", entity.getY(), "z", entity.getZ(), "alive", entity.isAlive(),
        "squad", groups.ofResident(id).map(g -> g.id() + " aboard=" + g.vehicles() + " phase=" + g.phase()).orElse("")));
}
return out;`,
  }),
});

/** The units the client's view from above knows: kind, id and members. */
export const UNITS = defineTask<void, string[]>({
  name: "folkways.promo.sortie-units", side: "client",
  source: javaTask({ body: `
var out = new ArrayList<String>();
for (var unit : io.github.izakyl.folkways.core.command.combat.net.ClientUnits.units()) {
  if (unit.kind() != io.github.izakyl.folkways.core.command.combat.net.UnitSnapshot.Kind.FACILITY) out.add(unit.kind() + " " + unit.id() + " " + unit.members());
}
return out;` }),
});

/** Takes the player out of their seat and sets them down at a point on the ground. */
export const STAND = defineTask<{ player: string; x: number; y: number; z: number }, string>({
  name: "folkways.promo.sortie-stand", side: "server",
  source: javaTask({ body: `
var args = Args.of(ctx);
var player = ctx.server().getPlayerList().getPlayerByName(args.string("player"));
player.stopRiding();
player.teleportTo(ctx.server().overworld(), args.number("x") + .5, args.number("y"), args.number("z") + .5, java.util.Set.of(), 0, 30);
return player.position().toString() + " riding=" + player.isPassenger();` }),
});

/** Count the stock in the loot area and the squad's own pack cells. */
export const HOARD = defineTask<{ min: number[]; max: number[]; ids: string[] }, { chests: number; packs: number; free: number }>({
  name: "folkways.promo.sortie-hoard", side: "server",
  source: javaTask({ imports: ["net.minecraft.core.BlockPos", "net.minecraft.world.Container", "io.github.izakyl.folkways.core.resident.api.Bodies"], body: `
var level = ctx.server().overworld();
var a = Args.of(ctx);
var min = a.list("min"); var max = a.list("max");
var lo = new BlockPos(((Number) min.get(0)).intValue(), ((Number) min.get(1)).intValue(), ((Number) min.get(2)).intValue());
var hi = new BlockPos(((Number) max.get(0)).intValue(), ((Number) max.get(1)).intValue(), ((Number) max.get(2)).intValue());
int chests = 0;
for (var pos : BlockPos.betweenClosed(lo, hi)) {
  if (level.getBlockEntity(pos) instanceof Container box) for (int i = 0; i < box.getContainerSize(); i++) chests += box.getItem(i).getCount();
}
int packs = 0;
int free = 0;
for (var raw : a.list("ids")) {
  var entity = level.getEntity(UUID.fromString((String) raw));
  if (entity == null || !entity.isAlive()) continue;
  var pack = Bodies.of(entity).orElseThrow().pack();
  for (int i = 0; i < pack.ownCells(); i++) {
    var stack = pack.getItem(i);
    packs += stack.getCount();
    if (stack.isEmpty()) free++;
  }
}
return Map.of("chests", chests, "packs", packs, "free", free);` }),
});

/** The drop pods near a point: kind, whether landed, and the colony each answers to as a crate. */
export const CRATES = defineTask<{ colony: string; x: number; z: number }, string[]>({
  name: "folkways.promo.sortie-crates", side: "server",
  source: javaTask({ imports: ["io.github.izakyl.folkways.vanilla.droppod.DropPodEntity", "net.minecraft.world.phys.AABB"], body: `
var a = Args.of(ctx);
var level = ctx.server().overworld();
var out = new ArrayList<String>();
var colony = UUID.fromString(a.string("colony"));
for (var pod : level.getEntitiesOfClass(DropPodEntity.class, new AABB(a.number("x") - 96, -64, a.number("z") - 96, a.number("x") + 96, 320, a.number("z") + 96))) {
  out.add(pod.kind() + " landed=" + pod.landed() + " at=" + pod.blockPosition() + " crate=" + pod.crate(colony).isPresent());
}
return out;` }),
});

/** Diagnostics: the squad's group as the server holds it, field by field, with each member's order. */
export const GROUP_DIAG = defineTask<{ colony: string; resident: string }, Record<string, string>>({
  name: "folkways.promo.sortie-group-diag", side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.command.combat.group.UnitGroups"],
    body: `
var a = Args.of(ctx);
var colony = Colonies.of(ctx.server(), UUID.fromString(a.string("colony"))).orElseThrow();
var group = UnitGroups.of(colony).ofResident(UUID.fromString(a.string("resident"))).orElse(null);
var out = new LinkedHashMap<String, String>();
if (group == null) { out.put("group", "none"); return out; }
out.put("group", group.id().toString());
out.put("members", group.members().toString());
out.put("aboard", group.vehicles().toString());
out.put("endReason", group.endReason().name());
${READ_COMMAND}
for (var f : command.getClass().getDeclaredFields()) {
    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
    f.setAccessible(true);
    var v = f.get(command);
    if (f.getName().equals("orders")) {
        var parts = new ArrayList<String>();
        for (var e : ((Map<?, ?>) v).entrySet()) {
            var o = e.getValue();
            String s = e.getKey().toString().substring(0, 8);
            for (var m : new String[]{"status", "destination"}) {
                try { var mm = o.getClass().getMethod(m); mm.setAccessible(true); s += " " + m + "=" + mm.invoke(o); } catch (Exception ex) { s += " " + m + "=?"; }
            }
            parts.add(s);
        }
        out.put("orders", String.join(" | ", parts));
    } else if (v != null && (f.getName().equals("loot") || f.getName().equals("points"))) {
        var sb = new StringBuilder();
        for (var g : v.getClass().getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(g.getModifiers()) || g.getName().equals("owner") || g.getName().equals("level")) continue;
            g.setAccessible(true);
            var w = g.get(v);
            sb.append(g.getName()).append('=').append(String.valueOf(w).length() > 200 ? String.valueOf(w).substring(0, 200) : w).append("; ");
        }
        for (var g : v.getClass().getSuperclass().getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(g.getModifiers()) || g.getName().equals("validate")) continue;
            g.setAccessible(true);
            var w = g.get(v);
            sb.append(g.getName()).append('=').append(String.valueOf(w).length() > 200 ? String.valueOf(w).substring(0, 200) : w).append("; ");
        }
        out.put(f.getName(), sb.toString());
    } else {
        var s = String.valueOf(v);
        out.put(f.getName(), s.length() > 300 ? s.substring(0, 300) : s);
    }
}
return out;`,
  }),
});

/** One line on a squad's loot order: phase, the stop it works, what it has set aside, and the commander's mode. */
export const LOOT_TRACE = defineTask<{ colony: string; resident: string; player: string }, string>({
  name: "folkways.promo.sortie-loot-trace", side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.core.command.combat.group.UnitGroups"],
    body: `
var a = Args.of(ctx);
var colony = Colonies.of(ctx.server(), UUID.fromString(a.string("colony"))).orElseThrow();
var group = UnitGroups.of(colony).ofResident(UUID.fromString(a.string("resident"))).orElse(null);
if (group == null) return "no group";
var out = new StringBuilder();
out.append("phase=").append(group.phase()).append(" endReason=").append(group.endReason())
    .append(" waiting=").append(group.waitingMembers()).append(" failedMembers=").append(group.failedMembers()).append(' ');
${READ_COMMAND}
var lf = command.getClass().getDeclaredField("loot");
lf.setAccessible(true);
var loot = lf.get(command);
if (loot != null) {
  for (var name : List.of("stop", "skipped", "unreachable")) {
    var f = loot.getClass().getDeclaredField(name);
    f.setAccessible(true);
    out.append(name).append('=').append(f.get(loot)).append(' ');
  }
} else out.append("loot=null ");
var player = ctx.server().getPlayerList().getPlayerByName(a.string("player"));
out.append("player=").append(player == null ? "offline" : player.gameMode.getGameModeForPlayer() + "@" + player.blockPosition().toShortString());
return out.toString();`,
  }),
});

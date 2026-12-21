import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";

// The raid's one camera: the view from above held at Diorama's own angle, so the map fades into the terrain without
// turning, and from there only panned and zoomed a little.

type Point = { x: number; y: number; z: number };
/** What the view looks at and how many blocks it sees from its middle to its top edge. */
export type Lens = { focus: Point; span: number };

const ASPECT = 16 / 9;

/** The lens holding every point in `window` (screen fractions from the top left), its projection taken as parallel. */
export function fitLens(points: Point[], pitch: number, window = { left: .08, right: .92, top: .1, bottom: .9 }): Lens {
  const sin = Math.sin(pitch * Math.PI / 180), cos = Math.cos(pitch * Math.PI / 180);
  const us = points.map(p => p.x), vs = points.map(p => p.z * sin - p.y * cos);
  const [u0, u1, v0, v1] = [Math.min(...us), Math.max(...us), Math.min(...vs), Math.max(...vs)];
  const span = Math.max((v1 - v0) / (window.bottom - window.top), (u1 - u0) / (window.right - window.left) / ASPECT) / 2;
  const u = (u0 + u1) / 2 - ((window.left + window.right) / 2 - .5) * 2 * span * ASPECT;
  const v = (v0 + v1) / 2 - ((window.top + window.bottom) / 2 - .5) * 2 * span;
  const y = points.reduce((t, p) => t + p.y, 0) / points.length;
  return { focus: { x: u, y, z: (v + y * cos) / sin }, span };
}

/**
 * Glides the view from above to a lens over `seconds`, eased, and holds it there against the pans that follow a
 * selected card. The camera keeps the map's own angle throughout. Returns at once with that angle.
 */
export const LENS = defineTask<Lens & { seconds?: number }, { yaw: number; pitch: number }>({
  name: "folkways.promo.sortie-lens", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.client.Minecraft",
    "net.minecraft.world.phys.Vec3",
    "net.neoforged.bus.api.EventPriority",
    "net.neoforged.neoforge.common.NeoForge",
    "net.neoforged.neoforge.client.event.ClientTickEvent",
    "net.neoforged.neoforge.client.event.RenderFrameEvent",
    "io.github.izakyl.folkways.core.front.client.Overhead",
    "io.github.izakyl.folkways.core.front.client.OverheadBackdrop",
    "io.github.izakyl.folkways.core.front.client.OverheadLens",
  ], body: `
var mc = Minecraft.getInstance();
var eye = mc.getCameraEntity();
if (eye == mc.player) throw new IllegalStateException("No overhead camera");
var args = Args.of(ctx);
var focusField = Overhead.class.getDeclaredField("focus");
focusField.setAccessible(true);
var lensField = Overhead.class.getDeclaredField("LENS");
lensField.setAccessible(true);
var lens = lensField.get(null);
var stretch = OverheadLens.class.getDeclaredField("stretch");
stretch.setAccessible(true);
var backdropField = Overhead.class.getDeclaredField("backdrop");
backdropField.setAccessible(true);
var alignment = Overhead.class.getDeclaredField("alignmentStart");
alignment.setAccessible(true);
var end = args.vec3("focus");
var angles = ((OverheadBackdrop) backdropField.get(null)).angles(end);
double base = mc.options.fov().get();
double aspect = mc.getWindow().getScreenWidth() / (double) mc.getWindow().getScreenHeight();
double distance = OverheadLens.dollyLimit(base, aspect, mc.options.getEffectiveRenderDistance() * 16.0);
double near = distance * Math.tan(Math.toRadians(base) / 2);
var here = (Vec3) focusField.get(null);
double seconds = args.value("seconds") == null ? 0 : args.number("seconds");
var start = here == null ? end : here;
double from = (double) stretch.get(lens), to = Math.max(0, Math.log(args.number("span") / near));
var offset = Vec3.directionFromRotation(angles.pitch(), angles.yaw()).normalize().scale(distance);
long began = System.nanoTime();
String key = "folkways.promo.sortie-lens";
var held = System.getProperties().remove("folkways.promo.sortie-view");
if (held != null) NeoForge.EVENT_BUS.unregister(held);
Object mine = new Object();
System.getProperties().put(key, mine);
java.util.function.Supplier<Boolean> pose = () -> {
  if (mc.getCameraEntity() != eye || System.getProperties().get(key) != mine) return false;
  double t = seconds <= 0 ? 1 : Math.min(1, (System.nanoTime() - began) / 1e9 / seconds);
  double eased = t * t * t * (t * (t * 6 - 15) + 10);
  double now = from + (to - from) * eased;
  // Pan in proportion to the zoom, so the end point slides steadily to the middle of the picture.
  double pan = Math.abs(to - from) < 1e-3 ? eased : (Math.exp(now) - Math.exp(from)) / (Math.exp(to) - Math.exp(from));
  try {
    var at = start.lerp(end, pan);
    focusField.set(null, at);
    stretch.set(lens, now);
    alignment.set(null, angles);
    var place = at.subtract(offset);
    eye.moveTo(place.x, place.y, place.z, angles.yaw(), angles.pitch());
    eye.setOldPosAndRot();
  } catch (ReflectiveOperationException e) {
    throw new RuntimeException(e);
  }
  return true;
};
new Object() {
  final java.util.function.Consumer<RenderFrameEvent.Pre> frame = event -> { if (!pose.get()) stop(); };
  final java.util.function.Consumer<ClientTickEvent.Post> tick = event -> { if (!pose.get()) stop(); };
  void stop() { NeoForge.EVENT_BUS.unregister(frame); NeoForge.EVENT_BUS.unregister(tick); }
  void go() {
    NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, RenderFrameEvent.Pre.class, frame);
    NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, ClientTickEvent.Post.class, tick);
  }
}.go();
pose.get();
return Map.of("yaw", angles.yaw(), "pitch", angles.pitch());` }),
});

/** Lets go of the lens, for a view placed off camera. */
export const UNLENS = defineTask<void, boolean>({
  name: "folkways.promo.sortie-unlens", side: "client",
  source: javaTask({ imports: ["io.github.izakyl.folkways.core.front.client.Overhead"], body: `
if (System.getProperties().remove("folkways.promo.sortie-lens") == null) return false;
for (var name : List.of("LENS", "alignmentStart")) {
  var field = Overhead.class.getDeclaredField(name);
  field.setAccessible(true);
  if (name.equals("LENS")) ((io.github.izakyl.folkways.core.front.client.OverheadLens) field.get(null)).reset();
  else field.set(null, null);
}
return true;` }),
});

import {
  defineTask, javaTask, screen, tick, type MinecraftClient, type MinecraftServer,
} from "@izakyl/blockwright-minecraft";
import { tapV } from "../shared/combat/overhead";
import { frames } from "../shared/harness/bw-helpers";

// The view from above with Diorama's map behind it, as tests/e2e/overhead-diorama.spec.ts drives it. A suite may not
// import another's helpers, so the spec keeps its own copies of these tasks.

export type Lens = { renderDistance?: number; effective?: number; compiled?: number; diorama: boolean; on: boolean;
  notches: number; yaw: number; pitch: number; span?: number; fov?: number; retreat?: number; mapAlpha?: number };

/** Scrolls the view from above outward by `notches` (inward when negative), as the mouse wheel does. */
export const ZOOM_OUT = defineTask<{ notches: number }, Lens>({
  name: "folkways.promo.overhead-diorama.zoom", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.client.Minecraft",
    "net.neoforged.fml.ModList",
    "io.github.izakyl.folkways.core.front.client.Overhead",
  ], body: `
var minecraft = Minecraft.getInstance();
double notches = Double.parseDouble(String.valueOf(ctx.arg("notches")));
var dolly = Overhead.class.getDeclaredMethod("dolly", double.class);
dolly.setAccessible(true);
double left = notches;
while (left >= 1) {
  dolly.invoke(null, -1.0D);
  left -= 1;
}
if (left != 0) {
  dolly.invoke(null, -left);
}
var out = new LinkedHashMap<String, Object>();
out.put("diorama", ModList.get().isLoaded("diorama"));
out.put("on", Overhead.camera().isPresent());
out.put("notches", notches);
out.put("renderDistance", minecraft.options.renderDistance().get());
out.put("effective", minecraft.options.getEffectiveRenderDistance());
out.put("compiled", minecraft.levelRenderer.countRenderedSections());
Overhead.camera().ifPresent(camera -> { out.put("yaw", camera.yaw()); out.put("pitch", camera.pitch()); });
Overhead.lens(minecraft).ifPresent(view -> {
  out.put("span", view.span()); out.put("fov", view.fov());
  out.put("retreat", view.retreat()); out.put("mapAlpha", view.mapAlpha());
});
return out;
` }),
});

export type Bar = { x: number; y: number; width: number; height: number; at: number; flat: number; map: number;
  mapAlpha?: number; retreat?: number };

/** Where the zoom bar stands, in GUI pixels, and where the view stands on it; given `to`, first stands the view there. */
export const ZOOM_BAR = defineTask<{ to?: number }, Bar>({
  name: "folkways.promo.overhead-diorama.zoom-bar", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.client.Minecraft",
    "net.minecraft.client.gui.components.AbstractWidget",
    "io.github.izakyl.folkways.core.front.client.Overhead",
  ], body: `
var minecraft = Minecraft.getInstance();
Object to = ctx.arg("to");
if (to != null) {
  var zoomTo = Overhead.class.getDeclaredMethod("zoomTo", double.class);
  zoomTo.setAccessible(true);
  zoomTo.invoke(null, Double.parseDouble(String.valueOf(to)));
}
var field = minecraft.screen.getClass().getDeclaredField("zoomBar");
field.setAccessible(true);
var bar = (AbstractWidget) field.get(minecraft.screen);
var zoom = Overhead.class.getDeclaredMethod("zoom", Minecraft.class);
zoom.setAccessible(true);
var stopsOf = Overhead.class.getDeclaredMethod("zoomStops", Minecraft.class);
stopsOf.setAccessible(true);
var stops = stopsOf.invoke(null, minecraft);
var out = new LinkedHashMap<String, Object>();
out.put("x", bar.getX()); out.put("y", bar.getY()); out.put("width", bar.getWidth()); out.put("height", bar.getHeight());
out.put("at", ((java.util.OptionalDouble) zoom.invoke(null, minecraft)).orElse(-1));
out.put("flat", stops.getClass().getMethod("flat").invoke(stops));
out.put("map", stops.getClass().getMethod("map").invoke(stops));
Overhead.lens(minecraft).ifPresent(view -> { out.put("mapAlpha", view.mapAlpha()); out.put("retreat", view.retreat()); });
return out;
` }),
});

/** Centres the view from above on a block, the camera kept at its angle. */
export const LOOK_AT = defineTask<{ x: number; y: number; z: number }, { ok: boolean }>({
  name: "folkways.promo.overhead-diorama.look-at", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.world.phys.Vec3",
    "io.github.izakyl.folkways.core.front.client.Overhead",
  ], body: `
Overhead.lookAt(new Vec3(((Number) ctx.arg("x")).doubleValue() + .5, ((Number) ctx.arg("y")).doubleValue() + .5,
  ((Number) ctx.arg("z")).doubleValue() + .5));
return Map.of("ok", true);
` }),
});

/**
 * Slides the view along the zoom bar from `from` to `to` over `seconds`, eased at both ends and set again each frame
 * rather than once a round trip; given `toward`, the spot it looks at drifts there on the same curve. Returns at once;
 * the slide runs on the render thread.
 */
export const ZOOM_GLIDE = defineTask<{ from: number; to: number; seconds: number; toward?: { x: number; y: number; z: number } },
  { ok: boolean }>({
  name: "folkways.promo.overhead-diorama.zoom-glide", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.world.phys.Vec3",
    "net.neoforged.bus.api.EventPriority",
    "net.neoforged.neoforge.common.NeoForge",
    "net.neoforged.neoforge.client.event.RenderFrameEvent",
    "io.github.izakyl.folkways.core.front.client.Overhead",
  ], body: `
double from = ((Number) ctx.arg("from")).doubleValue();
double to = ((Number) ctx.arg("to")).doubleValue();
double seconds = ((Number) ctx.arg("seconds")).doubleValue();
var zoomTo = Overhead.class.getDeclaredMethod("zoomTo", double.class);
zoomTo.setAccessible(true);
var focus = Overhead.class.getDeclaredField("focus");
focus.setAccessible(true);
var start = (Vec3) focus.get(null);
var toward = (Map<?, ?>) ctx.arg("toward");
var end = toward == null ? start : new Vec3(((Number) toward.get("x")).doubleValue() + .5,
  ((Number) toward.get("y")).doubleValue() + .5, ((Number) toward.get("z")).doubleValue() + .5);
long began = System.nanoTime();
boolean[] done = {false};
java.util.function.Consumer<RenderFrameEvent.Pre> step = event -> {
  if (done[0]) return;
  double t = Math.min(1, (System.nanoTime() - began) / 1e9 / seconds);
  double eased = t * t * t * (t * (t * 6 - 15) + 10);
  try {
    if (start != null) focus.set(null, start.lerp(end, eased));
    zoomTo.invoke(null, from + (to - from) * eased);
  } catch (Exception e) {
    done[0] = true;
    throw new RuntimeException(e);
  }
  if (t >= 1) done[0] = true;
};
NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderFrameEvent.Pre.class, step);
return Map.of("ok", true);
` }),
});

/**
 * Turns the view's labels and cards off, or back on to the general lens. A clean picture wants them off; the takes
 * that click cards need them back.
 */
export const LABELS = defineTask<{ shown: boolean }, { ok: boolean }>({
  name: "folkways.promo.overhead-diorama.labels", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.resources.ResourceLocation",
    "io.github.izakyl.folkways.core.front.api.ui.OverheadTools",
    "io.github.izakyl.folkways.core.front.client.Lens",
  ], body: `
var choose = Lens.class.getDeclaredMethod("choose", ResourceLocation.class);
choose.setAccessible(true);
choose.invoke(null, Boolean.TRUE.equals(ctx.arg("shown")) ? OverheadTools.GENERAL
  : ResourceLocation.fromNamespaceAndPath("folkways_promo", "none"));
return Map.of("ok", true);
` }),
});

/**
 * Leaves the zoom bar the only thing the view from above draws over the world, for a clean picture: its chips, the
 * View panel and their beds are taken off the screen until it is opened again. The key hints already keep away while
 * the HUD is hidden.
 */
export const ZOOM_BAR_ONLY = defineTask<void, { hidden: number }>({
  name: "folkways.promo.overhead-diorama.zoom-bar-only", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.client.Minecraft",
    "net.minecraft.client.gui.components.AbstractWidget",
    "net.minecraft.client.gui.screens.Screen",
  ], body: `
var screen = Minecraft.getInstance().screen;
var field = screen.getClass().getDeclaredField("zoomBar");
field.setAccessible(true);
var bar = field.get(screen);
var drawn = Screen.class.getDeclaredField("renderables");
drawn.setAccessible(true);
var renderables = (List<?>) drawn.get(screen);
int before = renderables.size();
renderables.removeIf(each -> each != bar);
for (var child : screen.children()) {
  if (child != bar && child instanceof AbstractWidget widget) widget.visible = false;
}
return Map.of("hidden", before - renderables.size());
` }),
});

/** Lets the client load the chunks around it and Diorama bake them, then opens the view from above. */
export async function openOverheadMapped(server: MinecraftServer, client: MinecraftClient, bake = 100) {
  await tick.sprint(server, bake);
  await frames(client, 200);
  await tapV(client);
  await screen.waitFor(client, "OverheadScreen", { timeoutMs: 8_000 });
  await frames(client, 20);
}

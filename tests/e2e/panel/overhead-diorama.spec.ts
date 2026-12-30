import { wheelUp } from "../../platforms/overlays";
import { java } from "../../platforms/java";
import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, media, screen, tick } from "@izakyl/blockwright-minecraft";
import { mkdirSync } from "node:fs";
import path from "node:path";
import { foundingBox, waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { foundBookColony, tapV } from "../../shared/combat/overhead";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { outAbs } from "../../shared/harness/out-paths";
import { seededServer } from "../../shared/harness/mod-settings";
import { frames, pressAtHovered, tryCommand } from "../../shared/harness/bw-helpers";
import { newRunId } from "../../shared/harness/run-id";
import { GROUND } from "../../shared/harness/stage";

type Lens = { renderDistance?: number; effective?: number; compiled?: number; diorama: boolean; on: boolean; notches: number; yaw: number; pitch: number;
  span?: number; fov?: number; retreat?: number; mapAlpha?: number };

// Scrolls the view from above outward by `notches` (inward when negative), as the mouse wheel does, and reads back its lens.
const ZOOM_OUT = defineTask<{ notches: number }, Lens>({
  name: "folkways.overhead-diorama.zoom", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.client.Minecraft",
    java.runtime,
    "io.github.izakyl.folkways.core.front.client.Overhead",
  ], body: `
var minecraft = Minecraft.getInstance();
double notches = Double.parseDouble(String.valueOf(ctx.arg("notches")));
var dolly = Overhead.class.getDeclaredMethod("dolly", double.class);
dolly.setAccessible(true);
// Whole notches one at a time, as a wheel turns; a fraction (a smooth wheel) or an inward turn at once.
double left = notches;
while (left >= 1) {
  dolly.invoke(null, -1.0D);
  left -= 1;
}
if (left != 0) {
  dolly.invoke(null, -left);
}
var out = new LinkedHashMap<String, Object>();
out.put("diorama", GameRuntime.isLoaded("diorama"));
out.put("on", Overhead.camera().isPresent());
out.put("notches", notches);
out.put("renderDistance", minecraft.options.renderDistance().get());
out.put("effective", minecraft.options.getEffectiveRenderDistance());
out.put("compiled", minecraft.levelRenderer.${java.renderedSections});
Overhead.camera().ifPresent(camera -> { out.put("yaw", camera.yaw()); out.put("pitch", camera.pitch()); });
Overhead.lens(minecraft).ifPresent(view -> {
  out.put("span", view.span()); out.put("fov", view.fov());
  out.put("retreat", view.retreat()); out.put("mapAlpha", view.mapAlpha());
});
return out;
` }),
});

type Bar = { x: number; y: number; width: number; height: number; at: number; flat: number; map: number;
  mapAlpha?: number; retreat?: number };

// Where the zoom bar stands, in GUI pixels, and where the view stands on it; or, given `to`, first stands the view there.
const ZOOM_BAR = defineTask<{ to?: number }, Bar>({
  name: "folkways.overhead-diorama.zoom-bar", side: "client",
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

// Centres the view from above on a block, the camera kept at its angle.
const LOOK_AT = defineTask<{ x: number; y: number; z: number }, { ok: boolean }>({
  name: "folkways.overhead-diorama.look-at", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.world.phys.Vec3",
    "io.github.izakyl.folkways.core.front.client.Overhead",
  ], body: `
Overhead.lookAt(new Vec3(((Number) ctx.arg("x")).doubleValue() + .5, ((Number) ctx.arg("y")).doubleValue() + .5,
  ((Number) ctx.arg("z")).doubleValue() + .5));
return Map.of("ok", true);
` }),
});

// Use Diorama's own screen coordinates (not Folkways' forward projection) to test the pointer inverse.
const MAP_PICK = defineTask<{ x: number; y: number; z: number }, { x: number; y: number; z: number; alpha: number }>({
  name: "folkways.overhead-diorama.map-pick", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.client.Minecraft",
    "net.minecraft.world.level.ClipContext",
    "dev.diorama.api.MapView",
    "dev.diorama.api.ViewPlace",
    "io.github.izakyl.folkways.core.front.client.Overhead",
  ], body: `
var minecraft = Minecraft.getInstance();
var view = Overhead.lens(minecraft).orElseThrow();
var focus = Overhead.looksAt(minecraft).orElseThrow();
var field = Overhead.class.getDeclaredField("backdrop");
field.setAccessible(true);
var backdrop = field.get(null);
var mapField = backdrop.getClass().getDeclaredField("map");
mapField.setAccessible(true);
var map = (MapView) mapField.get(backdrop);
int width = minecraft.getWindow().getGuiScaledWidth();
int height = minecraft.getWindow().getGuiScaledHeight();
var place = ViewPlace.builder(0, 0, width, height).center(focus.x, focus.y, focus.z)
  .zoom(Math.max(ViewPlace.MIN_ZOOM, Math.min(ViewPlace.MAX_ZOOM, height / (2 * view.span())))).build();
var pixel = map.project(place, ((Number) ctx.arg("x")).doubleValue() + .5,
  ((Number) ctx.arg("y")).doubleValue() + .5, ((Number) ctx.arg("z")).doubleValue() + .5);
var ray = Overhead.screenRay(pixel.x(), pixel.y()).orElseThrow();
var hit = minecraft.level.clip(new ClipContext(ray.origin(), ray.origin().add(ray.direction().scale(512)),
  ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, minecraft.player));
var pos = hit.getBlockPos();
return Map.of("x", pos.getX(), "y", pos.getY(), "z", pos.getZ(), "alpha", view.mapAlpha());
` }),
});

type Point = { x: number; y: number; z: number };
type Camera = { position: Point; focus?: Point; subject?: Point; direction: Point;
  pitch: number; fov: number; mapAlpha: number };

const CAMERA = defineTask<{ level?: boolean }, Camera>({
  name: "folkways.overhead-diorama.camera", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.client.Minecraft",
    "net.minecraft.world.phys.Vec3",
    "io.github.izakyl.folkways.core.front.client.Overhead",
    "io.github.izakyl.folkways.core.front.api.ui.Dock",
  ], body: `
var minecraft = Minecraft.getInstance();
if (Boolean.TRUE.equals(ctx.arg("level"))) {
  var orbit = Overhead.class.getDeclaredMethod("orbit", double.class, double.class);
  orbit.setAccessible(true);
  orbit.invoke(null, 0.0, -120.0);
}
var camera = Overhead.camera().orElseThrow();
var point = (java.util.function.Function<Vec3, Map<String, Double>>) v -> Map.of("x", v.x, "y", v.y, "z", v.z);
var out = new LinkedHashMap<String, Object>();
out.put("position", point.apply(camera.position()));
out.put("direction", point.apply(Vec3.directionFromRotation(camera.pitch(), camera.yaw())));
out.put("pitch", camera.pitch());
camera.focus().ifPresent(v -> out.put("focus", point.apply(v)));
Dock.shown().flatMap(Dock.Content::stands).ifPresent(spot -> out.put("subject", point.apply(spot.at())));
var lens = Overhead.lens(minecraft);
out.put("fov", lens.map(v -> v.fov()).orElse((double) minecraft.options.fov().get()));
out.put("mapAlpha", lens.map(v -> v.mapAlpha()).orElse(0.0));
return out;
` }),
});

const POINTER_DOLLY = defineTask<void, { error: number; moved: number }>({
  name: "folkways.overhead-diorama.pointer-dolly", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.client.Minecraft",
    "net.minecraft.world.level.ClipContext",
    "net.minecraft.world.phys.HitResult",
    "io.github.izakyl.folkways.core.front.client.Overhead",
  ], body: `
var mc = Minecraft.getInstance();
double x = mc.getWindow().getGuiScaledWidth() * .6;
double y = mc.getWindow().getGuiScaledHeight() * .6;
var ray = Overhead.projection(mc).ray(x, y);
var hit = mc.level.clip(new ClipContext(ray.origin(), ray.origin().add(ray.direction().scale(128)),
  ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
if (hit.getType() != HitResult.Type.BLOCK) throw new IllegalStateException("Pointer must be over terrain");
var before = Overhead.camera().orElseThrow().position();
mc.screen.mouseScrolled(x, y, ${wheelUp});
var after = Overhead.camera().orElseThrow().position();
var target = hit.getLocation();
return Map.of("error", target.subtract(after).normalize().distanceTo(ray.direction()),
  "moved", before.distanceTo(after));
` }),
});

// The zoom bar's own layout, as ZoomBar draws it: an end button eleven high, then two pixels, then the track.
const trackTop = (bar: Bar) => bar.y + 13;
const trackBottom = (bar: Bar) => bar.y + bar.height - 13;
const handleY = (bar: Bar, at = bar.at) => trackTop(bar) + Math.round(at * (trackBottom(bar) - trackTop(bar) - 1));
const middleX = (bar: Bar) => bar.x + Math.floor(bar.width / 2);

/** A colony with a village beside it, mapped by Diorama, seen from above. */
async function overheadBesideVillage(): Promise<E2EPair & { chest: { x: number; y: number; z: number } }> {
  const run = newRunId();
  const pair = await launchPair({ config: "blockwright.toml#diorama",
    server: { instance: seededServer(`diorama-server-${run}`) }, client: { instance: `diorama-client-${run}` } });
  const { server, client } = pair;
  const player = await waitForGroundedPlayer(server);
  const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
  await GROUND.lay(server, foundingBox(origin));
  await tryCommand(server, `place structure minecraft:village_plains ${origin.x + 40} ${origin.y} ${origin.z}`);
  const founded = await foundBookColony(server, client, player.name, origin, 1);
  // Let the client load the chunks and Diorama bake them.
  await tick.sprint(server, 100);
  await frames(client, 200);
  await tapV(client);
  await screen.waitFor(client, "OverheadScreen", { timeoutMs: 8_000 });
  await frames(client, 20);
  return Object.assign(pair, { chest: founded.foodChest });
}

test("zooming the view from above out flattens it and hands over to Diorama's map", async ({}, testInfo) => {
  test.setTimeout(360_000);
  const shots = outAbs("e2e", "shots", "overhead-diorama");
  mkdirSync(shots, { recursive: true });
  let pair: E2EPair | undefined;
  try {
    pair = await overheadBesideVillage();
    const { client } = pair;
    await media.screenshot(client, { path: path.join(shots, "00-start.png") });

    const steps = [1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 4, 4];
    const lenses: Lens[] = [];
    for (const [i, notches] of steps.entries()) {
      const lens = await client.run(ZOOM_OUT, { notches });
      lenses.push(lens);
      await frames(client, 20);
      await media.screenshot(client, { path: path.join(shots, `${String(i + 1).padStart(2, "0")}-zoom.png`) });
    }
    testInfo.annotations.push({ type: "lens", description: JSON.stringify(lenses) });
    expect(lenses[0].diorama, "the diorama profile installs Diorama").toBe(true);
    expect(lenses.some(lens => (lens.retreat ?? 0) > 0), "zooming out retreats the lens").toBe(true);
    expect(lenses.some(lens => (lens.mapAlpha ?? 0) >= 1), "and finally hands over to the map").toBe(true);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

test("the zoom bar shows the three stretches and drags the view from above out to the map", async ({}, testInfo) => {
  test.setTimeout(360_000);
  const shots = outAbs("e2e", "shots", "overhead-diorama");
  mkdirSync(shots, { recursive: true });
  let pair: (E2EPair & { chest: { x: number; y: number; z: number } }) | undefined;
  try {
    pair = await overheadBesideVillage();
    const { client } = pair;
    // Away from the bar, it is left alone long enough to fade back.
    await input.move(client, { x: 200, y: 200 });
    await frames(client, 240);
    await media.screenshot(client, { path: path.join(shots, "bar-00-idle.png") });

    const start = await client.run(ZOOM_BAR, {});
    expect(start.flat).toBeGreaterThan(0);
    expect(start.map, "with Diorama there is a map stretch").toBeLessThan(1);
    const round = await client.run(ZOOM_BAR, { to: start.flat / 2 });
    await frames(client, 10);
    await media.screenshot(client, { path: path.join(shots, "bar-01-3d.png") });
    expect(round.mapAlpha ?? 0).toBe(0);

    // Pointed at, it tells what the wheel does.
    await input.move(client, { x: middleX(round), y: trackTop(round) + 4 });
    await frames(client, 10);
    await media.screenshot(client, { path: path.join(shots, "bar-02-hover.png") });

    // Taken by its handle and dragged to the foot, past the tabletop to the map.
    await input.move(client, { x: middleX(round), y: handleY(round) });
    await frames(client, 3);
    await input.button(client, { button: "left", action: "press" });
    const tabletop = handleY(round, (round.flat + round.map) / 2);
    const steps = 12;
    let shotTabletop = false;
    for (let i = 1; i <= steps; i++) {
      const y = Math.round(handleY(round) + (trackBottom(round) + 4 - handleY(round)) * i / steps);
      if (!shotTabletop && y >= tabletop) {
        await input.move(client, { x: middleX(round), y: tabletop });
        await frames(client, 10);
        await media.screenshot(client, { path: path.join(shots, "bar-03-tabletop.png") });
        const middle = await client.run(ZOOM_BAR, {});
        expect(middle.at, "half way down the tabletop").toBeGreaterThan(middle.flat);
        expect(middle.at).toBeLessThan(middle.map);
        shotTabletop = true;
      }
      await input.move(client, { x: middleX(round), y });
      await frames(client, 3);
    }
    await input.button(client, { button: "left", action: "release" });
    await frames(client, 20);
    const mapped = await client.run(ZOOM_BAR, {});
    await media.screenshot(client, { path: path.join(shots, "bar-04-map.png") });
    testInfo.annotations.push({ type: "bar", description: JSON.stringify({ start, round, mapped }) });
    expect(mapped.at).toBeCloseTo(1, 3);
    expect(mapped.mapAlpha, "dragged to the foot, the map has taken over").toBe(1);

    // The + end steps back in by a notch, as the wheel does.
    await input.move(client, { x: middleX(mapped), y: mapped.y + 5 });
    await frames(client, 3);
    await input.button(client, { button: "left", action: "press" });
    await input.button(client, { button: "left", action: "release" });
    await frames(client, 5);
    const stepped = await client.run(ZOOM_BAR, {});
    expect(stepped.at).toBeLessThan(mapped.at);

    // At maximum zoom out, an off-centre known block must still be picked at its Diorama pixel.
    await client.run(LOOK_AT, { ...pair.chest, x: pair.chest.x + 16 });
    await client.run(ZOOM_BAR, { to: 1 });
    await frames(client, 10);
    const picked = await client.run(MAP_PICK, pair.chest);
    expect(picked).toEqual({ ...pair.chest, alpha: 1 });

    // The map a little way past where it is whole, before it zooms far out.
    await client.run(ZOOM_BAR, { to: mapped.map + (1 - mapped.map) * .3 });
    await input.move(client, { x: 200, y: 200 });
    await frames(client, 20);
    await media.screenshot(client, { path: path.join(shots, "bar-05-map-near.png") });

    // Back near, with the hints' new wheel and drag icons and the bar lit; a tool of the open group picked wears the
    // wheel in its corner.
    await client.run(ZOOM_BAR, { to: start.flat / 2 });
    await pressAtHovered(client, 569, 38);
    await input.move(client, { x: 200, y: 200 });
    await frames(client, 10);
    await media.screenshot(client, { path: path.join(shots, "bar-06-hints.png") });

    // A card opened from above stands at the right; the bar keeps clear of it.
    await input.key(client, { keyCode: 256 });
    await client.run(LOOK_AT, pair.chest);
    await frames(client, 10);
    const size = await client.run(ZOOM_BAR, {});
    await pressAtHovered(client, 640, 360, 5);
    await frames(client, 40);
    await media.screenshot(client, { path: path.join(shots, "bar-07-card.png") });
    testInfo.annotations.push({ type: "card", description: JSON.stringify(size) });
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

test("a shallow camera tips down when zooming out into the lens", async ({}, testInfo) => {
  test.setTimeout(360_000);
  let pair: E2EPair | undefined;
  try {
    pair = await overheadBesideVillage();
    const { client } = pair;
    const pointer = await client.run(POINTER_DOLLY);
    expect(pointer.moved).toBeGreaterThan(0.2);
    expect(pointer.error, "the terrain beneath the pointer stays on its ray").toBeLessThan(0.01);
    await frames(client, 3);
    const before = await client.run(CAMERA, { level: true });
    expect(before.pitch).toBeCloseTo(10);
    await client.run(ZOOM_OUT, { notches: 24 });
    const after = await client.run(CAMERA, {});
    expect(after.pitch).toBeGreaterThanOrEqual(45);
    expect(after.fov).toBeLessThan(before.fov);
    expect(after.focus).toBeDefined();
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

test("selecting a world card makes its subject the camera focus until dismissed", async ({}, testInfo) => {
  test.setTimeout(360_000);
  let pair: (E2EPair & { chest: Point }) | undefined;
  try {
    pair = await overheadBesideVillage();
    const { client } = pair;
    await client.run(LOOK_AT, pair.chest);
    await frames(client, 10);
    await pressAtHovered(client, 640, 360, 5);
    await frames(client, 40);
    const selected = await client.run(CAMERA, {});
    expect(selected.subject).toBeDefined();
    expect(selected.focus).toBeDefined();
    // The dock converts storage coordinates through a float world transform.
    for (const axis of ["x", "y", "z"] as const) {
      expect(selected.focus![axis]).toBeCloseTo(selected.subject![axis], 6);
    }
    await input.key(client, { keyCode: 256 });
    await frames(client, 10);
    const dismissed = await client.run(CAMERA, {});
    expect(dismissed.subject).toBeUndefined();
    expect(dismissed.position).toEqual(selected.position);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

// A film of the whole handoff, out to the map and back, for judging it by eye: FOLKWAYS_OVERHEAD_VIDEO=1.
test("films the view from above zooming out to Diorama's map and back", async ({}, testInfo) => {
  test.skip(!process.env.FOLKWAYS_OVERHEAD_VIDEO, "set FOLKWAYS_OVERHEAD_VIDEO=1 to film the handoff");
  test.setTimeout(360_000);
  const out = outAbs("e2e", "shots", "overhead-diorama");
  mkdirSync(out, { recursive: true });
  let pair: E2EPair | undefined;
  try {
    pair = await overheadBesideVillage();
    const { client } = pair;
    const recording = await media.record(client, { path: path.join(out, "lod-handoff.mp4"), fps: 30 });
    await frames(client, 45);
    // A quarter notch every few frames: about 18 notches out, a pause on the map, then all the way back.
    for (let i = 0; i < 72; i++) {
      await client.run(ZOOM_OUT, { notches: .25 });
      await frames(client, 8);
    }
    await frames(client, 60);
    for (let i = 0; i < 72; i++) {
      await client.run(ZOOM_OUT, { notches: -.25 });
      await frames(client, 8);
    }
    await frames(client, 45);
    const result = await recording.stop();
    testInfo.annotations.push({ type: "video", description: JSON.stringify(result) });
    expect(result.frames).toBeGreaterThan(0);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

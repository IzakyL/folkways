import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, type MinecraftClient } from "@izakyl/blockwright-minecraft";
import { hoverElement, panelElements } from "../ldlib2";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { box, changed, detail, picture, reddish, share, type Box, type Picture } from "../shared/capture/pixels";
import { VisualRun } from "../shared/capture/visual-kit";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { RESIZE } from "../shared/combat/rts-fixtures";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { seededServer } from "../shared/harness/mod-settings";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { clickTab } from "../shared/ui/colony-pages";
import { editorPress } from "../shared/ui/editor";

const DESIGN = "folkways.design.";
const SHIP = "folkways.ship_editor.";
const EDITOR = "folkways.editor.";
const WELL = DESIGN + "pattern.folkways_vanilla.timber.well";
const ESCAPE = 256;
const SCALE = 2;
const GUI = { width: 640, height: 360 };

type Scene = { handles: number; axes: string[]; ghost: number; ghostFits: boolean; focus: number; zones: number;
  dimming: boolean; shell: number };

// The editor's scene, read from its own fields: the handles on a selected part, the held part's ghost and whether it
// fits, the cells a layer keeps lit, the district's zones and how many blocks are translucent. With `red`, the ghost
// shown is turned to its refused look, the one it wears where its blocks would land on another part's. With `bare` 1
// the handles are taken off for a picture without them, and with `bare` 2 put back.
const SCENE = defineTask<{ red: number; bare: number }, Scene | null>({
  name: "folkways.visual.editor.scene", side: "client",
  source: javaTask({
    imports: ["com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen", "com.lowdragmc.lowdraglib2.gui.ui.UIElement",
      "java.util.ArrayDeque", "net.minecraft.client.Minecraft"],
    body: `
var a = Args.of(ctx);
if (!(Minecraft.getInstance().screen instanceof ModularUIScreen screen)) return null;
var elements = new ArrayDeque<UIElement>();
elements.add(screen.modularUI.ui.getRootElement());
Object found = null;
while (!elements.isEmpty() && found == null) {
  var element = elements.removeFirst();
  if (element.getClass().getSimpleName().equals("ShipScene") && element.isDisplayed()) found = element;
  elements.addAll(element.getChildren());
}
if (found == null) return null;
final Object scene = found;
var type = scene.getClass();
java.util.function.Function<String, Object> field = name -> {
  try {
    var it = type.getDeclaredField(name);
    it.setAccessible(true);
    return it.get(scene);
  } catch (ReflectiveOperationException error) {
    throw new IllegalStateException(error);
  }
};
var ghost = (Map<?, ?>) field.apply("ghost");
if (a.integer("red") == 1 && !ghost.isEmpty()) {
  var turn = type.getDeclaredMethod("ghost", Map.class, boolean.class);
  turn.setAccessible(true);
  turn.invoke(scene, new java.util.LinkedHashMap<>(ghost), false);
}
var put = type.getDeclaredMethod("handles", Map.class);
put.setAccessible(true);
var kept = "folkways.visual.editor.handles";
if (a.integer("bare") == 1) {
  System.getProperties().put(kept, field.apply("handles"));
  put.invoke(scene, Map.of());
} else if (a.integer("bare") == 2 && System.getProperties().get(kept) != null) {
  put.invoke(scene, System.getProperties().remove(kept));
}
var handles = (Map<?, ?>) field.apply("handles");
var axes = new ArrayList<String>();
for (var handle : handles.values()) {
  var grip = handle.getClass().getDeclaredMethod("grip");
  grip.setAccessible(true);
  var way = handle.getClass().getDeclaredMethod("way");
  way.setAccessible(true);
  axes.add(grip.invoke(handle) + ":" + way.invoke(handle));
}
var layers = field.apply("layers");
var dimming = layers.getClass().getDeclaredMethod("dimming");
dimming.setAccessible(true);
var out = new HashMap<String, Object>();
out.put("handles", handles.size());
out.put("axes", axes);
out.put("ghost", ((Map<?, ?>) field.apply("ghost")).size());
out.put("ghostFits", field.apply("ghostFits"));
out.put("focus", ((Set<?>) field.apply("focus")).size());
out.put("zones", ((List<?>) field.apply("zones")).size());
out.put("dimming", dimming.invoke(layers));
out.put("shell", ((java.util.List<?>) field.apply("shell")).size());
return out;`,
  }),
});

// The game's own tutorial hint stands at the top right over the editor's bar; a returning player never sees it.
const NO_TUTORIAL = defineTask<void, boolean>({
  name: "folkways.visual.editor.no-tutorial", side: "client",
  source: javaTask({ imports: ["net.minecraft.client.Minecraft", "net.minecraft.client.tutorial.TutorialSteps"], body: `
var mc = Minecraft.getInstance();
mc.options.tutorialStep = TutorialSteps.NONE;
mc.getTutorial().setStep(TutorialSteps.NONE);
mc.getToasts().clear();
return true;` }),
});

// A pixel near one of the handle colours: the X axis red, Y green, Z blue.
const AXES = [[0xE8, 0x57, 0x4C], [0x7C, 0xCB, 0x4E], [0x4F, 0x9B, 0xEA]];
const axisInk = (r: number, g: number, b: number) =>
  AXES.some(([ar, ag, ab]) => Math.abs(r - ar) + Math.abs(g - ag) + Math.abs(b - ab) < 70);
const ghostInk = (r: number, g: number, b: number) => reddish(r, g, b) && r > 150;
const overlaps = (a: Box, b: Box) => a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom;

type Shown = { id: string; x: number; y: number; width: number; height: number; text?: string };
const boxOf = (element: Shown): Box => box(element.x, element.y, element.width, element.height);

async function editorPair(config: string, scope: string) {
  const id = newRunId();
  const pair = await launchPair({
    config,
    server: { instance: seededServer(`visual-${scope}-server-${id}`), trace: tracePath("visual", `${scope}-server`) },
    client: { instance: `visual-${scope}-client-${id}`, trace: tracePath("visual", `${scope}-client`) },
  });
  const { server, client } = pair;
  const grounded = await waitForGroundedPlayer(server);
  const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
  const founded = await foundColonyFast(server, client, grounded.name, { origin, residentCount: 0 });
  await client.run(RESIZE, { width: 1280, height: 720, scale: SCALE });
  await client.run(QUIET_TOASTS);
  await client.run(NO_TUTORIAL);
  await frames(client, 10);
  await openColonyPanelViaBook(server, client, grounded.name, founded.standBlock);
  await clickTab(client, "folkways.tab.blueprints");
  return pair;
}

function helpers(client: MinecraftClient, run: VisualRun) {
  const element = async (id: string) =>
    (await panelElements(client)).find(e => e.id === id && e.displayed) as Shown | undefined;
  const must = async (id: string) => {
    const found = await element(id);
    expect(found, `${id} is shown`).toBeDefined();
    return found!;
  };
  const press = editorPress(client);
  const scene = async () => {
    const read = await client.run(SCENE, { red: 0, bare: 0 });
    expect(read, "the editor's scene is open").not.toBeNull();
    return read!;
  };
  const shoot = async (name: string, subject: string, worldState: Record<string, unknown> = {}): Promise<Picture> => {
    await frames(client, 8);
    await run.shot(client, name, { subject, worldState, hard: true });
    return picture(run.rel(`${name}.png`), SCALE);
  };
  // A drag a frame at a time, as a hand makes it, so the panels see every step.
  const drag = async (from: { x: number; y: number }, to: { x: number; y: number }, steps = 10) => {
    await input.move(client, from);
    await frames(client, 2);
    await input.button(client, { button: "left", action: "press" });
    await frames(client, 2);
    for (let step = 1; step <= steps; step++) {
      await input.move(client, { x: Math.round(from.x + (to.x - from.x) * step / steps),
        y: Math.round(from.y + (to.y - from.y) * step / steps) });
      await frames(client, 1);
    }
    await input.button(client, { button: "left", action: "release" });
    await frames(client, 4);
  };
  return { element, must, press, scene, shoot, drag };
}

// The building editor photographed piece by piece: its top bar and layers menu, a window dragged by its title, a held
// part's ghost and the red one where it cannot go, the axis arrows and face handles on a selected part, the rest translucent
// under the pipes and wiring layer, and a district filling the view, rerolled and painted with the exclusion brush.
test("building editor: bar, layers, windows, ghost, handles, transparency and districts", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("editor");
  let pair: E2EPair | undefined;
  try {
    pair = await editorPair("blockwright.toml", "editor");
    const { client } = pair;
    const { element, must, press, scene, shoot, drag } = helpers(client, run);
    const status = async () => (await element(DESIGN + "status"))?.text;
    const blocks = async () => Number((await status())?.match(/\d+/)?.[0] ?? 0);

    await press(DESIGN + "open");
    const bar = await must(EDITOR + "bar");
    const view = boxOf(await must(DESIGN + "scene"));
    const empty = await shoot("editor-empty", "the building editor opened empty: top bar, hierarchy and the open ground");
    expect(bar.y, "the bar sits at the top").toBeLessThan(12);
    expect(bar.width, "the bar runs across the screen").toBeGreaterThan(GUI.width * 0.5);
    expect(detail(empty, boxOf(bar)), "the bar's words and buttons are drawn").toBeGreaterThan(10);
    const hierarchy = await must("folkways.window.editor.design.hierarchy");
    expect(overlaps(boxOf(hierarchy), boxOf(bar)), "the hierarchy stays clear of the bar").toBe(false);
    expect(await element("folkways.window.editor.design.tray")).toBeUndefined();

    await press(EDITOR + "menu.file");
    await must(DESIGN + "program");
    await press(EDITOR + "menu.view");
    await must(DESIGN + "materials");
    expect(await element(EDITOR + "menu.file.items")).toBeUndefined();
    await shoot("editor-view", "the View menu with the hierarchy open");
    await input.key(client, { keyCode: ESCAPE });
    await frames(client, 4);
    expect(await element(EDITOR + "menu.view.items")).toBeUndefined();

    // The layers menu opens under its button, every layer a named row on screen.
    await press(EDITOR + "layers");
    const menu = await must(EDITOR + "layers.menu");
    const rows = (await panelElements(client)).filter(e => e.displayed
      && (e.id === "folkways.design.wiring" || e.id?.startsWith(EDITOR + "layer."))) as Shown[];
    const menuShot = await shoot("editor-layers", "the layers menu open under the top bar");
    // The building editor offers the wiring and excluded-cells layers.
    expect(rows.map(row => row.id).sort(), "the menu lists the layers")
      .toEqual(["folkways.design.wiring", EDITOR + "layer.excluded"]);
    for (const row of rows) {
      expect(row.x >= menu.x - 1 && row.x + row.width <= menu.x + menu.width + 1, `${row.id} lies in the menu`).toBe(true);
      expect(detail(menuShot, boxOf(row)), `${row.id} has its name drawn`).toBeGreaterThan(8);
    }
    expect(menu.y + menu.height, "the menu fits on the screen").toBeLessThanOrEqual(GUI.height);
    await press(EDITOR + "layers");

    // A window goes where its title bar is dragged.
    await press(DESIGN + "tray");
    const tray = await must("folkways.window.editor.design.tray");
    const grip = { x: Math.round(tray.x + 12), y: Math.round(tray.y + 5) };
    await drag(grip, { x: grip.x + 60, y: grip.y + 30 });
    const moved = await must(tray.id);
    await shoot("editor-window-dragged", `${tray.id} dragged 60 right and 30 down by its title bar`);
    expect(Math.abs(moved.x - tray.x - 60), "the window followed the drag across").toBeLessThan(4);
    expect(Math.abs(moved.y - tray.y - 30), "the window followed the drag down").toBeLessThan(4);
    await drag({ x: grip.x + 60, y: grip.y + 30 }, grip);

    // A first part lands at once; selected, it wears arrows along its axes and handles on its faces.
    await press(WELL);
    await expect.poll(blocks).toBeGreaterThan(0);
    const one = await blocks();
    let selected = await scene();
    if (selected.handles === 0) {
      await input.click(client, { x: Math.round((view.left + view.right) / 2), y: Math.round((view.top + view.bottom) / 2) });
      await frames(client, 6);
      selected = await scene();
    }
    await input.move(client, { x: 2, y: 2 });
    run.note("selected", selected);
    expect(selected.handles, "the selected part has handles").toBeGreaterThanOrEqual(6);
    expect(new Set(selected.axes.map(axis => axis.split(":")[0])), "it can be moved and resized")
      .toEqual(new Set(["MOVE", "SIZE"]));
    const handled = await shoot("editor-handles", "the placed well selected: axis arrows and face handles",
      { axes: selected.axes });
    await client.run(SCENE, { red: 0, bare: 1 });
    const bare = await shoot("editor-handles-off", "the same well with its handles taken off, for comparison");
    await client.run(SCENE, { red: 0, bare: 2 });
    expect((await scene()).handles).toBe(selected.handles);
    const axisShare = { with: share(handled, view, axisInk), without: share(bare, view, axisInk) };
    run.note("axis_ink", axisShare);
    expect(axisShare.with - axisShare.without, "the handles are drawn in the axis colours").toBeGreaterThan(0.002);
    expect(changed(bare, handled, view), "the handles show in the scene").toBeGreaterThan(0.004);

    // A second held part follows the pointer as a ghost; turned to its refused look it shows red.
    await press(WELL);
    const spot = { x: Math.round(view.left + (view.right - view.left) * 0.62), y: Math.round(view.top + (view.bottom - view.top) * 0.62) };
    await input.move(client, spot);
    await frames(client, 6);
    const held = await scene();
    expect(held.ghost, "the held part shows a ghost").toBeGreaterThan(0);
    expect(held.ghostFits, "where it would go it fits").toBe(true);
    const ghostShot = await shoot("editor-ghost", "a second well held over open ground beside the first");
    expect(changed(handled, ghostShot, view), "the ghost shows in the scene").toBeGreaterThan(0.01);
    expect(await blocks(), "holding places nothing").toBe(one);
    await client.run(SCENE, { red: 1, bare: 0 });
    await frames(client, 2);
    const refused = await scene();
    expect(refused.ghostFits).toBe(false);
    const redShot = await shoot("editor-ghost-refused", "the held well's ghost in its red, cannot-place look");
    const red = share(redShot, view, ghostInk);
    run.note("ghost_red", { fits: share(ghostShot, view, ghostInk), refused: red });
    expect(red, "a refused ghost is red").toBeGreaterThan(share(ghostShot, view, ghostInk) + 0.01);
    await input.key(client, { keyCode: ESCAPE });
    await frames(client, 4);
    expect(await blocks()).toBe(one);

    // The well has no wiring, so its blocks should move into the translucent shell.
    await input.move(client, { x: 2, y: 2 });
    const lit = await shoot("editor-layer-off", "the well with no layer on");
    await press(EDITOR + "layers");
    await press("folkways.design.wiring");
    await press(EDITOR + "layers");
    await input.move(client, { x: 2, y: 2 });
    const wiring = await scene();
    expect(wiring.dimming).toBe(true);
    const transparent = await shoot("editor-layer-wiring", "the well shell becomes translucent around the wiring");
    expect(wiring.shell, "non-wiring blocks are rendered in the translucent pass").toBeGreaterThan(0);
    const difference = changed(lit, transparent, view);
    run.note("transparency", { difference, shell: wiring.shell, focus: wiring.focus });
    expect(difference, "the wiring layer changes the visible shell").toBeGreaterThan(0.02);
    await press(EDITOR + "layers");
    await press("folkways.design.wiring");
    await press(EDITOR + "layers");
    expect(await scene()).toMatchObject({ dimming: false, shell: 0 });

    // A district fills the view; a new seed lays it out again; the brush paints cells out of it.
    await press(DESIGN + "district.folkways_vanilla.residential");
    await expect.poll(status).toMatch(/\d+ × \d+/);
    await frames(client, 40);
    await input.move(client, { x: 2, y: 2 });
    const district = await shoot("editor-district", "a residential district laid out to fill the view");
    expect(detail(district, view), "the district fills the view with buildings").toBeGreaterThan(18);
    // The bar's name, summary and buttons each keep to their own place, however long the summary grows.
    const title = await must(EDITOR + "title");
    const summary = await must(DESIGN + "status");
    const reroll = await must(DESIGN + "reroll");
    run.note("bar_parts", { title, summary, reroll });
    expect(title.width, "the editor's name keeps its width").toBeGreaterThanOrEqual(4.5 * "Building editor".length);
    expect(summary.width, "the district dimensions and seed have room to render").toBeGreaterThan(100);
    expect(title.x + title.width, "the summary starts after the name").toBeLessThanOrEqual(summary.x + 1);
    expect(summary.x + summary.width, "the summary ends before the buttons").toBeLessThanOrEqual(reroll.x + 1);
    const seed = async () => (await status())?.match(/\d+$/)?.[0];
    const before = await seed();
    await press(DESIGN + "reroll");
    await expect.poll(seed).not.toBe(before);
    await frames(client, 40);
    await input.move(client, { x: 2, y: 2 });
    const rerolled = await shoot("editor-district-rerolled", "the same district after a reroll", { before });
    const rerolledShare = changed(district, rerolled, view);
    run.note("reroll_changed", rerolledShare);
    expect(rerolledShare, "a reroll lays the district out anew").toBeGreaterThan(0.05);

    const zones = (await scene()).zones;
    await press(DESIGN + "brush");
    const from = { x: Math.round(view.left + (view.right - view.left) * 0.4), y: Math.round(view.top + (view.bottom - view.top) * 0.55) };
    await drag(from, { x: from.x + 40, y: from.y + 10 }, 12);
    await frames(client, 20);
    await input.move(client, { x: 2, y: 2 });
    const painted = await scene();
    run.note("brush_zones", { before: zones, after: painted.zones });
    const brushed = await shoot("editor-district-brush", "cells painted out of the district with the brush");
    expect(changed(rerolled, brushed, view), "the painted cells show").toBeGreaterThan(0.005);
    expect(painted.zones, "the painted cells are marked").not.toBe(zones);
    await press(DESIGN + "undo", "edit");

    run.expectTaken(["editor-empty", "editor-view", "editor-layers", "editor-window-dragged", "editor-handles", "editor-handles-off",
      "editor-ghost", "editor-ghost-refused", "editor-layer-off", "editor-layer-wiring", "editor-district",
      "editor-district-rerolled", "editor-district-brush"]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

// The ship editor: a held room's ghost snapping to a port of the ship, put down there.
test("ship editor: a held room snaps to a port and is put down there", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("editor-ship");
  let pair: E2EPair | undefined;
  try {
    pair = await editorPair("blockwright.toml#ship-editor", "editor-ship");
    const { client } = pair;
    const { element, must, press, scene, shoot } = helpers(client, run);
    const roomsTitle = async () => {
      const [title, summary] = [await must(EDITOR + "title"), await must(SHIP + "status")];
      expect(title.x + title.width, "the summary starts after the editor's name").toBeLessThanOrEqual(summary.x + 1);
    };
    const rooms = async () => Number((await element(SHIP + "status"))?.text?.match(/^(\d+) /)?.[1] ?? 0);

    await press("folkways.blueprints.new_ship");
    await must("folkways.window.editor.ship.tree");
    expect(await element("folkways.window.editor.ship.tray")).toBeUndefined();
    await press(SHIP + "tray");
    await press(SHIP + "room.folkways_vanilla.ship_cockpit");
    await expect.poll(rooms).toBe(1);
    await input.move(client, { x: 2, y: 2 });
    const first = await shoot("ship-first", "the cockpit alone in the ship editor");
    await roomsTitle();
    const view = boxOf(await must(SHIP + "scene"));

    await hoverElement(client, { id: SHIP + "room.folkways_vanilla.ship_corridor" }, { scrollIntoView: true });
    await input.button(client, { button: "left", action: "press" });
    await frames(client, 2);
    // Over the cockpit the pointer finds one of its ports, and the corridor's ghost snaps to it.
    let at: { x: number; y: number } | undefined;
    for (const [fx, fy] of [[0.5, 0.5], [0.45, 0.5], [0.55, 0.5], [0.5, 0.42], [0.5, 0.58], [0.4, 0.45], [0.6, 0.55]]) {
      const spot = { x: Math.round(view.left + (view.right - view.left) * fx), y: Math.round(view.top + (view.bottom - view.top) * fy) };
      await input.move(client, spot);
      await frames(client, 6);
      const now = await scene();
      if (now.ghost > 0 && now.ghostFits) {
        at = spot;
        break;
      }
    }
    expect(at, "somewhere over the cockpit the corridor snaps to a port").toBeDefined();
    const snapped = await shoot("ship-snapped", "a corridor held over the cockpit, snapped to its port", { at });
    expect(changed(first, snapped, view), "the snapped ghost shows").toBeGreaterThan(0.01);
    expect(await rooms(), "holding places nothing").toBe(1);
    await input.button(client, { button: "left", action: "release" });
    await expect.poll(rooms).toBe(2);
    await input.move(client, { x: 2, y: 2 });
    const joined = await shoot("ship-joined", "the corridor put down on the cockpit's port");
    expect(changed(first, joined, view), "the corridor stands in the scene").toBeGreaterThan(0.01);
    expect(detail(joined, view)).toBeGreaterThan(10);

    run.expectTaken(["ship-first", "ship-snapped", "ship-joined"]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

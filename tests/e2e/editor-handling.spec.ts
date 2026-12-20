import { expect, test } from "@playwright/test";
import { input, media } from "@izakyl/blockwright-minecraft";
import { existsSync, readFileSync } from "node:fs";
import path from "node:path";
import { hoverElement, panelElements } from "../ldlib2";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { seededServer } from "../shared/harness/mod-settings";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { clickTab } from "../shared/ui/colony-pages";
import { editorPress } from "../shared/ui/editor";

const DESIGN = "folkways.design.";
const SHIP = "folkways.ship_editor.";
const ESCAPE = 256;

test("building editor holds parts, toggles layers and rerolls a district", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({ config: "blockwright.toml", server: { instance: seededServer(`editor-handling-${run}`) },
      client: { instance: `editor-handling-client-${run}` } });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    const founded = await foundColonyFast(server, client, grounded.name, { origin, residentCount: 0 });
    await openColonyPanelViaBook(server, client, grounded.name, founded.standBlock);
    await clickTab(client, "folkways.tab.blueprints");
    const press = editorPress(client);
    const shot = async (name: string) => {
      await frames(client, 8);
      await media.screenshot(client, { path: testInfo.outputPath(`${name}.png`), hideGui: false });
    };
    const element = async (id: string) => (await panelElements(client)).find(e => e.id === id && e.displayed);
    const status = async () => (await element(DESIGN + "status"))?.text;
    const blocks = async () => Number((await status())?.match(/\d+/)?.[0] ?? 0);

    await press(DESIGN + "open");
    await shot("building-empty");
    await press(DESIGN + "tray");
    await press(DESIGN + "pattern.folkways_vanilla.timber.well");
    await expect.poll(blocks).toBeGreaterThan(0);
    const one = await blocks();
    await shot("building-placed");

    // Dragging from the catalogue previews the second part until release.
    const well = await hoverElement(client, { id: DESIGN + "pattern.folkways_vanilla.timber.well" },
      { scrollIntoView: true });
    await input.button(client, { button: "left", action: "press" });
    await frames(client, 2);
    await input.move(client, { x: well.x + 12, y: well.y });
    await frames(client, 2);
    const scene = await element(DESIGN + "scene");
    expect(scene).toBeDefined();
    const spot = { x: Math.round(scene!.x + scene!.width * 0.62), y: Math.round(scene!.y + scene!.height * 0.62) };
    await input.move(client, spot);
    await frames(client, 6);
    await shot("building-held");
    expect(await blocks()).toBe(one);
    await input.button(client, { button: "left", action: "release" });
    await expect.poll(blocks).toBe(2 * one);
    await shot("building-two");

    // Saving replays the generated script against the drawing, including the dropped instance.
    await press(DESIGN + "name");
    await input.key(client, { text: "wells" });
    await press(DESIGN + "save");
    const file = path.join(client.instance.instanceDir, "folkways", "pattern", "wells.star");
    await expect.poll(() => existsSync(file)).toBe(true);
    expect(readFileSync(file, "utf8").match(/instance\(/g)).toHaveLength(2);
    await press("folkways.editor.layers");
    await shot("building-layers");
    await press("folkways.editor.layers");

    // Holding another and pressing Esc puts nothing down.
    await press(DESIGN + "pattern.folkways_vanilla.timber.well");
    await input.key(client, { keyCode: ESCAPE });
    await frames(client, 4);
    expect(await blocks()).toBe(2 * one);
    expect(await element(DESIGN + "scene")).toBeDefined();
    await press(DESIGN + "undo", "edit");
    await expect.poll(blocks).toBe(one);

    // A district fills the view; a new seed lays it out again.
    await press(DESIGN + "district.folkways_vanilla.residential");
    await expect.poll(status).toMatch(/\d+ × \d+/);
    await expect.poll(async () => (await element("folkways.editor.progress")) !== undefined).toBe(true);
    await frames(client, 40);
    await shot("district");
    const seed = async () => (await status())?.match(/\d+$/)?.[0];
    const before = await seed();
    expect(before).toBeDefined();
    await press(DESIGN + "reroll");
    await expect.poll(seed).not.toBe(before);
    await frames(client, 40);
    await shot("district-rerolled");
    await press(DESIGN + "brush");
    await shot("district-brush");
    await press(DESIGN + "undo", "edit");
    await expect.poll(seed).toBe(before);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

test("ship editor holds a room over its ports and shows the wiring layer", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({ config: "blockwright.toml#ship-editor", server: { instance: seededServer(`ship-handling-${run}`) },
      client: { instance: `ship-handling-client-${run}` } });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    const founded = await foundColonyFast(server, client, grounded.name, { origin, residentCount: 0 });
    await openColonyPanelViaBook(server, client, grounded.name, founded.standBlock);
    await clickTab(client, "folkways.tab.blueprints");
    const press = editorPress(client);
    const shot = async (name: string) => {
      await frames(client, 8);
      await media.screenshot(client, { path: testInfo.outputPath(`${name}.png`), hideGui: false });
    };
    const element = async (id: string) => (await panelElements(client)).find(e => e.id === id && e.displayed);
    const status = async () => (await element(DESIGN + "status"))?.text;
    const blocks = async () => Number((await status())?.match(/\d+/)?.[0] ?? 0);

    await press("folkways.blueprints.new_ship");
    await press(SHIP + "tray");
    await press(SHIP + "room.folkways_vanilla.ship_cockpit");
    await expect.poll(async () => (await element(SHIP + "status"))?.text).toMatch(/^1 /);
    await shot("ship-first");
    await press(SHIP + "room.folkways_vanilla.ship_corridor");
    const space = await element(SHIP + "scene");
    await input.move(client, { x: Math.round(space!.x + space!.width / 2), y: Math.round(space!.y + space!.height / 2) });
    await frames(client, 8);
    await shot("ship-held");
    await input.key(client, { keyCode: ESCAPE });
    await press("folkways.editor.help.toggle");
    await shot("ship-help");
    await press("folkways.editor.help.toggle");
    await press("folkways.editor.layers");
    await press("folkways.design.wiring");
    await expect.poll(async () => (await element("folkways.design.wiring.legend")) !== undefined).toBe(true);
    await shot("ship-wiring");
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

import { expect, test } from "@playwright/test";
import { input } from "@izakyl/blockwright-minecraft";
import { existsSync, readFileSync } from "node:fs";
import path from "node:path";
import { panelElements, waitForElement } from "../ldlib2";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { seededServer } from "../shared/harness/mod-settings";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { clickTab } from "../shared/ui/colony-pages";
import { editorPress } from "../shared/ui/editor";

const PREFIX = "folkways.design.";

test("building editor forks templates, saves local edits in place and exports a blueprint", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({ config: "blockwright.toml", server: { instance: seededServer(`building-editor-${run}`) },
      client: { instance: `building-editor-client-${run}` } });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    const founded = await foundColonyFast(server, client, grounded.name, { origin, residentCount: 0 });
    await openColonyPanelViaBook(server, client, grounded.name, founded.standBlock);
    await clickTab(client, "folkways.tab.blueprints");
    const press = editorPress(client, PREFIX);
    await press("open");
    await press("tray");
    await press("search");
    await input.key(client, { text: "WALL" });
    await frames(client, 4);
    const matches = (await panelElements(client)).filter(e => e.displayed).map(e => e.id);
    expect(matches).toContain(PREFIX + "pattern.folkways_vanilla.city_wall");
    expect(matches).not.toContain(PREFIX + "district.folkways_vanilla.residential");
    const backspace = 259;
    for (const _ of "WALL") {
      await input.key(client, { keyCode: backspace });
    }
    await frames(client, 4);
    const shown = async (id: string) => (await panelElements(client)).find(e => e.id === id && e.displayed);
    const visibleText = async () => (await panelElements(client)).filter(e => e.displayed).map(e => e.text);
    const status = async () => (await shown(PREFIX + "status"))?.text;
    const toast = async () => (await shown("folkways.editor.toast"))?.text;
    await press("district.folkways_vanilla.residential");
    await expect.poll(status).toMatch(/\d+ × \d+/);
    // A part taken into an empty drawing is put down at once.
    await press("pattern.folkways_vanilla.city_wall");
    await expect.poll(status).toMatch(/\d+ blocks/);
    // A bundled pattern can only be forked. Its broken draft below must stay separate.
    expect(await visibleText()).toContain("Read-only template");
    await press("source");
    await waitForElement(client, { id: PREFIX + "code" });
    await expect.poll(status).toMatch(/\d+ blocks/);
    await press("code");
    await input.key(client, { keyCode: 65, modifiers: ["ctrl"] });
    await input.key(client, { text: "$" });
    await press("preview");
    await expect.poll(toast).toContain("Cannot complete edit");
    await press("back");
    await press("remove", "edit");
    await expect.poll(status).toBe("Nothing drawn yet");
    await press("new", "file");
    await expect.poll(status).toBe("5 blocks");
    await press("name");
    await input.key(client, { text: "sample" });
    await press("save");
    const script = path.join(client.instance.instanceDir, "folkways", "pattern", "sample.star");
    await expect.poll(() => existsSync(script)).toBe(true);
    expect(existsSync(path.join(server.instance.instanceDir, "folkways", "pattern", "sample.star"))).toBe(false);
    const original = readFileSync(script, "utf8");
    expect(original).toContain("width = 1");
    expect(original).not.toContain("instance(");
    expect(await shown(PREFIX + "pattern.local.sample")).toBeDefined();
    // The forked draft keeps its broken buffer; taken up again, its preview still fails and Esc drops it.
    await press("draft.1");
    await press("source");
    await press("preview");
    await expect.poll(toast).toContain("Cannot complete edit");
    await press("back");
    await input.key(client, { keyCode: 256 });
    await expect.poll(status).toBe("5 blocks");
    // A cottage held over the drawing goes down where the pointer clicks; undo takes it away again.
    await press("pattern.folkways_vanilla.timber.cottage");
    const scene = (await shown(PREFIX + "scene"))!;
    const spot = { x: Math.round(scene.x + scene.width * 0.5), y: Math.round(scene.y + scene.height * 0.75) };
    await input.move(client, spot);
    await frames(client, 6);
    await input.click(client, spot);
    await expect.poll(status).not.toBe("5 blocks");
    await press("undo", "edit");
    await expect.poll(status).toBe("5 blocks");
    await press("export_blueprint", "file");
    const file = path.join(client.instance.instanceDir, "folkways", "blueprint", "sample.nbt");
    await expect.poll(() => existsSync(file)).toBe(true);

    // Open the local pattern in a new session and save directly without entering a name or making a draft.
    await press("leave", "file");
    await press("open");
    await press("tray");
    await press("pattern.local.sample");
    await expect.poll(status).toBe("5 blocks");
    await press("tray");
    expect(await visibleText()).not.toContain("Read-only template");
    await press("shape.row.0");
    await press("shape.width.plus");
    await expect.poll(status).toBe("10 blocks");
    await press("save");
    await expect.poll(() => readFileSync(script, "utf8")).toBe(original.replace("width = 1", "width = 2"));
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

import { expect, test, type TestInfo } from "@playwright/test";
import { input, media } from "@izakyl/blockwright-minecraft";
import { existsSync, readFileSync } from "node:fs";
import path from "node:path";
import { clickElement, panelElements, waitForElement } from "../ldlib2";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { seededServer } from "../shared/harness/mod-settings";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { clickTab } from "../shared/ui/colony-pages";

async function withBlueprints(testInfo: TestInfo, config: string, check: (client: E2EPair["client"]) => Promise<void>) {
  test.setTimeout(BUDGET.heavy);
  const run = newRunId();
  const pair = await launchPair({ config, server: { instance: seededServer(`cga-editor-${run}`) },
    client: { instance: `cga-editor-client-${run}` } });
  try {
    const { client, server } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    const founded = await foundColonyFast(server, client, grounded.name, { origin, residentCount: 0 });
    await openColonyPanelViaBook(server, client, grounded.name, founded.standBlock);
    await clickTab(client, "folkways.tab.blueprints");
    await check(client);
  } catch (error) {
    pair.failing(error);
    throw error;
  } finally {
    await pair.teardown(testInfo);
  }
}

function editor(client: E2EPair["client"], prefix: string) {
  const label = async (id: string) => (await panelElements(client)).find(e => e.id === id && e.displayed)?.text;
  const press = async (key: string) => {
    await clickElement(client, { id: prefix + key }, { scrollIntoView: true });
    await frames(client, 4);
  };
  return { press, status: () => label(prefix + "status"), toast: () => label("folkways.editor.toast") };
}

test("shape edits preserve computed arguments and both instances survive a program round trip", async ({}, testInfo) => {
  await withBlueprints(testInfo, "blockwright.toml", async client => {
    const { press, status, toast } = editor(client, "folkways.design.");
    await press("open");
    await press("new");
    await expect.poll(status).toBe("5 blocks");
    await press("hierarchy");
    await press("shape.row.0");

    // The pillar takes its height from a knob. Editing a literal here would discard that binding.
    await press("shape.height.plus");
    await expect.poll(toast).toContain("No unique integer literal");
    expect(await status()).toBe("5 blocks");
    await press("shape.width.plus");
    await expect.poll(status).toBe("10 blocks");
    await media.screenshot(client, { path: testInfo.outputPath("shape-hierarchy.png"), hideGui: false });
    await press("shape.mode");
    await press("shape.height.plus");
    await expect.poll(status).toBe("12 blocks");
    await press("undo");
    await expect.poll(status).toBe("10 blocks");
    await press("hierarchy");
    await press("duplicate");
    await expect.poll(status).toBe("20 blocks");

    await press("name");
    await input.key(client, { text: "twins" });
    await press("program");
    await press("program.save");
    const target = path.join(client.instance.instanceDir, "folkways", "pattern", "twins.star");
    await expect.poll(() => existsSync(target)).toBe(true);
    const source = readFileSync(target, "utf8");
    expect(source.match(/instance\(/g)).toHaveLength(2);
    expect(source).toContain("width = 2");
    expect(source).toContain("site.count(");

    await press("leave");
    await press("open");
    await press("pattern.local.twins");
    await expect.poll(status).toBe("20 blocks");
    await press("program");
    await press("program.preview");
    await expect.poll(status).toBe("20 blocks");
    await press("hierarchy");
    await waitForElement(client, { id: "folkways.design.shape.part.1" });
  });
});

test("ship hierarchy selects a room and the source window rejects broken code without losing it", async ({}, testInfo) => {
  await withBlueprints(testInfo, "blockwright.toml#ship-editor", async client => {
    const { press, status, toast } = editor(client, "folkways.ship_editor.");
    await clickElement(client, { id: "folkways.blueprints.new_ship" });
    await press("room.folkways_vanilla.ship_cockpit");
    await expect.poll(status).toMatch(/^1 /);
    await press("tree");
    await press("tree.room.1");
    await media.screenshot(client, { path: testInfo.outputPath("ship-hierarchy.png"), hideGui: false });
    await press("tree");
    await press("name");
    await input.key(client, { keyCode: 65, modifiers: ["ctrl"] });
    await input.key(client, { text: "voyage" });
    await press("source");
    await press("export");
    const file = path.join(client.instance.instanceDir, "folkways", "pattern", "voyage.star");
    await expect.poll(() => existsSync(file)).toBe(true);
    expect(readFileSync(file, "utf8")).toContain("return route([room_1])");
    await press("undo");
    await expect.poll(status).not.toMatch(/^1 /);
    await press("load");
    await expect.poll(status).toMatch(/^1 /);
    await press("code");
    await input.key(client, { keyCode: 65, modifiers: ["ctrl"] });
    await input.key(client, { text: "$" });
    await press("apply");
    await expect.poll(toast).toMatch(/Cannot apply ship/);
    expect(await status()).toMatch(/^1 /);
    await press("reset");
    await press("apply");
    await waitForElement(client, { id: "folkways.ship_editor.code" });
    await expect.poll(status).toMatch(/^1 /);
  });
});

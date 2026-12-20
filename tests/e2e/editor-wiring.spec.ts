import { expect, test } from "@playwright/test";
import { existsSync, readFileSync } from "node:fs";
import path from "node:path";
import { seedInstance } from "@izakyl/blockwright-client";
import { input, media } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements } from "../ldlib2";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { markSeeded, seededServer } from "../shared/harness/mod-settings";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { clickTab } from "../shared/ui/colony-pages";
import { editorPress } from "../shared/ui/editor";

const PREFIX = "folkways.design.";

const CABINET = `accepts = ["zone"]

def ports(site):
    return [port("rear", "rs2", "north", point(0, 0, 0))]

def draw(site):
    return [blocks("wall", {point(x, y, 0): "minecraft:stone_bricks" for x in range(-2, 3) for y in range(4)})]
`;

test("building editor traces generated storage cables through walls and updates on undo", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = newRunId();
  let pair: E2EPair | undefined;
  try {
    const instance = `editor-wiring-client-${run}`;
    seedInstance(instance, { cwd: process.cwd() }).write("folkways/pattern/cabinet.star", CABINET);
    markSeeded(instance);
    pair = await launchPair({ config: "blockwright.toml#rs2", server: { instance: seededServer(`editor-wiring-${run}`) },
      client: { instance } });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    const founded = await foundColonyFast(server, client, grounded.name, { origin, residentCount: 0 });
    await openColonyPanelViaBook(server, client, grounded.name, founded.standBlock);
    await clickTab(client, "folkways.tab.blueprints");
    const press = editorPress(client, PREFIX);
    await press("open");
    await press("tray");
    const legend = async () => (await panelElements(client))
      .find(element => element.id === PREFIX + "wiring.legend" && element.displayed)?.text;
    await press("pattern.local.cabinet");
    await clickElement(client, { id: "folkways.editor.layers" });
    await press("wiring");
    await expect.poll(legend).toContain("Refined Storage × 0");
    // A copy goes down flush beside the first, and a cable joins the two.
    await press("duplicate", "edit");
    await expect.poll(legend).toMatch(/Refined Storage × [1-9]/);
    await press("fit", "view");
    await media.screenshot(client, { path: testInfo.outputPath("wiring.png"), hideGui: false });
    await press("name");
    await input.key(client, { keyCode: 65, modifiers: ["ctrl"] });
    await input.key(client, { text: "wired" });
    await press("program", "file");
    await press("program.save");
    const file = path.join(client.instance.instanceDir, "folkways", "pattern", "wired.star");
    await expect.poll(() => existsSync(file)).toBe(true);
    expect(readFileSync(path.join(path.dirname(file), "cabinet.star"), "utf8")).toBe(CABINET);
    expect(readFileSync(file, "utf8")).toContain("route([part_1, part_2])");
    await press("undo", "edit");
    await expect.poll(legend).toContain("Refined Storage × 0");
    await input.key(client, { keyCode: 88 });
    await frames(client, 4);
    await expect.poll(legend).toBeUndefined();
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

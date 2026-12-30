import { expect, test } from "@playwright/test";
import { input, tick, world } from "@izakyl/blockwright-minecraft";
import { existsSync } from "node:fs";
import path from "node:path";
import { clickElement, panelElements, waitForElement } from "../../ldlib2";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { BUDGET } from "../../shared/harness/budgets";
import { frames } from "../../shared/harness/bw-helpers";
import { seededServer } from "../../shared/harness/mod-settings";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";
import { CAPTURE_BLUEPRINT, xyz } from "../../shared/ui/blueprint-tasks";
import { clickTab } from "../../shared/ui/colony-pages";

const PREFIX = "folkways.blueprints.";

test("the blueprint book page renames, shares and requires two presses to delete", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({ config: "blockwright.toml", server: { instance: seededServer(`blueprint-management-${run}`) },
      client: { instance: `blueprint-management-client-${run}` } });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    const founded = await foundColonyFast(server, client, grounded.name, { origin, residentCount: 0 });
    const colony = String(founded.evidence.colonyId);
    const old = "book-capture", renamed = "book-renamed";
    const shelf = path.join(server.instance.instanceDir, "folkways", "blueprint");
    const exists = (name: string) => existsSync(path.join(shelf, name + ".nbt"));
    const settle = async () => { await tick.sprint(server, 5); await frames(client, 4); };
    await world.command(server, `setblock ${origin.x} ${origin.y} ${origin.z} minecraft:stone`);
    await client.run(CAPTURE_BLUEPRINT, { colony, name: old, min: xyz(origin), max: xyz(origin) });
    await expect.poll(async () => { await settle(); return exists(old); }).toBe(true);
    await openColonyPanelViaBook(server, client, grounded.name, founded.standBlock);
    await clickTab(client, "folkways.tab.blueprints");
    const row = (name: string) => PREFIX + "entry.local.blueprint." + name;
    await waitForElement(client, { id: row(old) });
    await clickElement(client, { id: row(old) }, { scrollIntoView: true });
    await clickElement(client, { id: PREFIX + "rename.name" }, { scrollIntoView: true });
    await input.key(client, { text: renamed });
    await clickElement(client, { id: PREFIX + "rename" }, { scrollIntoView: true });
    await expect.poll(async () => { await settle(); return exists(renamed) && !exists(old); }).toBe(true);
    await waitForElement(client, { id: row(renamed) });
    await clickElement(client, { id: row(renamed) }, { scrollIntoView: true });
    await clickElement(client, { id: PREFIX + "share" }, { scrollIntoView: true });
    await expect.poll(async () => { await settle(); return (await panelElements(client)).some(e => e.id === PREFIX + "unshare"); }).toBe(true);
    await clickElement(client, { id: PREFIX + "unshare" }, { scrollIntoView: true });
    await expect.poll(async () => { await settle(); return (await panelElements(client)).some(e => e.id === PREFIX + "share"); }).toBe(true);
    await clickElement(client, { id: PREFIX + "delete" }, { scrollIntoView: true });
    expect(exists(renamed), "first press must not delete the file").toBe(true);
    await clickElement(client, { id: PREFIX + "delete" });
    await expect.poll(async () => { await settle(); return exists(renamed); }).toBe(false);
    await waitForElement(client, { id: row(renamed) }, { state: "absent" });
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

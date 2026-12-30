import { rules } from "../../platforms/game-rules";
import { expect, test } from "@playwright/test";
import { input, screen, tick, type MinecraftClient } from "@izakyl/blockwright-minecraft";
import { clickElement, waitForElement } from "../../ldlib2";
import { tryCommand, waitForGroundedPlayer, type Vec } from "../../shared/colony/colony-founding";
import { BIND_COLONY, runColonyTask } from "../../shared/colony/colony-tasks";
import {
  DISTRICT_BRUSH, DISTRICT_CAMERA, DISTRICT_PROJECT, HELD_DISTRICTS, buttonLabels, paintResidentialBlock, pressButton, wheelBrush,
  type HeldDistrict,
} from "../../shared/colony/district-tool";
import { layFloor, tapV } from "../../shared/combat/overhead";
import { BUDGET } from "../../shared/harness/budgets";
import { frames } from "../../shared/harness/bw-helpers";
import { ensureOut, tracePath } from "../../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";

const BOOK_ITEM = "folkways_core:colony_book";
// The district picked docks its card down the right, as every card from above does.
const CARD = "folkways.district.card";
const OVERRIDE = "Paint over districts";
const COMPLETE = "Complete immediately";
const KEY_ESCAPE = 256;

test("view from above: the district tool paints, stops at or paints over other districts, and finishes at once in creative", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  ensureOut("e2e");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  const evidence: any = {};
  try {
    pair = await launchPair({
      server: { trace: tracePath("e2e", "district-tool-server"), instance: `district-tool-server-${runId}` },
      client: { trace: tracePath("e2e", "district-tool-client"), instance: `district-tool-client-${runId}` },
    });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const at = { x: Math.round(grounded.pos.x), y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) };
    await tryCommand(server, rules.noMobSpawning);
    await layFloor(server, { x: at.x - 40, z: at.z - 40 }, { x: at.x + 40, z: at.z + 40 }, at.y,
      "minecraft:grass_block", 8);
    await tryCommand(server, `tp ${grounded.name} ${at.x + 0.5} ${at.y} ${at.z + 0.5} 0 0`);
    await tryCommand(server, `item replace entity ${grounded.name} weapon.mainhand with ${BOOK_ITEM}`);
    await tick.sprint(server, 5);
    evidence.colony = await runColonyTask(server, BIND_COLONY, { player: grounded.name });

    const settle = async (ticks = 20) => {
      await tick.sprint(server, ticks);
      await frames(client, 4);
    };
    const held = () => server.run(HELD_DISTRICTS, { player: grounded.name, floor: at.y, above: 8 });
    // A click on the ground, a stroke of one dab, at a spot of the plain, the camera set down over it first.
    const dab = async (spot: Vec) => {
      await client.run(DISTRICT_CAMERA, { at: spot, yaw: 0, pitch: 62, distance: 24 });
      await frames(client, 3);
      const seen = await client.run(DISTRICT_PROJECT, { points: [spot.x + 0.5, spot.y, spot.z + 0.5] });
      const point = { x: Math.round(seen.at[0].x), y: Math.round(seen.at[0].y) };
      await input.move(client, point);
      await frames(client, 2);
      await input.click(client, point);
      await settle();
    };
    const putCardAway = async () => {
      await waitForElement(client, { id: CARD }, { timeoutMs: 10_000 });
      await input.key(client, { keyCode: KEY_ESCAPE });
      await settle(5);
      await waitForElement(client, { id: CARD }, { state: "absent", timeoutMs: 8_000 });
    };
    const centre = { x: at.x, y: at.y, z: at.z - 14 };
    const spot = (dx: number) => ({ x: centre.x + dx, y: centre.y, z: centre.z });

    await tapV(client);
    await screen.waitFor(client, "OverheadScreen", { timeoutMs: 8_000 });
    await client.run(DISTRICT_CAMERA, { at: centre, yaw: 0, pitch: 62, distance: 24 });
    await pressButton(client, "Districts");
    await settle();
    // The tool's settings are buttons of the view under it: the kinds, the pen and how what is painted meets others.
    const labels = await buttonLabels(client);
    for (const label of ["Residential", "Farm", "Forestry", "Road", "Paint", "Erase", "Auto repair",
      OVERRIDE]) {
      expect(labels, `the tool offers ${label}`).toContain(label);
    }
    expect(labels, "finishing at once is for creative only").not.toContain(COMPLETE);
    await pressButton(client, "Residential");
    await pressButton(client, "Auto repair");

    // Ctrl and the wheel size the brush a cell each side a notch, from 3 to 15.
    const seen = await client.run(DISTRICT_PROJECT, { points: [centre.x + 0.5, centre.y, centre.z + 0.5] });
    await wheelBrush(client, { x: Math.round(seen.at[0].x), y: Math.round(seen.at[0].y) }, 6);
    expect((await client.run(DISTRICT_BRUSH, undefined)).brush, "six notches up make a brush of 15").toBe(15);

    // A click on the ground is a stroke of one dab: it is painted at once, and the new district's card opens.
    await dab(spot(0));
    expect(await waitForElement(client, { id: CARD }, { timeoutMs: 10_000 }), "the painted district shows its card")
      .toBeTruthy();
    expect(await waitForElement(client, { text: "Residential" }), "the card is the residential district's")
      .toBeTruthy();

    // Deleting takes a second press on the same button, then the card goes with the district.
    await clickElement(client, { id: "folkways.district.do.delete" });
    await clickElement(client, { id: "folkways.district.do.delete" });
    await settle();
    await waitForElement(client, { id: CARD }, { state: "absent", timeoutMs: 10_000 });
    expect(await held(), "the district is gone").toEqual([]);

    // Painted again; then farmland dabbed half over it stops at its edge, as the tool starts set to.
    await dab(spot(0));
    await putCardAway();
    const residential = only(await held(), /residential$/);
    await pressButton(client, "Farm");
    await dab(spot(9));
    await putCardAway();
    const blocked = await held();
    const farmland = only(blocked, /farm$/);
    evidence.blocked = { residential: residential.columns.length, farmland: farmland.columns.length };
    expect(farmland.columns.length, "the farmland keeps the ground outside").toBeGreaterThan(0);
    expect(shared(farmland, residential), "the farmland stops at the residential district").toEqual([]);
    expect(only(blocked, /residential$/).columns.length, "the residential district keeps its ground")
      .toBe(residential.columns.length);

    // Set to paint over districts, forestry dabbed over the other side takes that ground from it.
    await pressButton(client, OVERRIDE);
    await pressButton(client, "Forestry");
    await dab(spot(-9));
    await putCardAway();
    const overridden = await held();
    const forestry = only(overridden, /forestry$/);
    const cut = only(overridden, /residential$/);
    evidence.overridden = { residential: cut.columns.length, forestry: forestry.columns.length };
    expect(shared(forestry, residential).length, "the forestry took residential ground").toBeGreaterThan(0);
    expect(shared(forestry, cut), "no ground is held twice").toEqual([]);
    expect(cut.columns.length, "the residential district gave ground up").toBeLessThan(residential.columns.length);
    await pressButton(client, OVERRIDE);

    await pressButton(client, "Road");
    await waitForButton(client, OVERRIDE, true);
    await pressButton(client, "Residential");
    await waitForButton(client, OVERRIDE, true);

    // In creative the tool offers to finish what is painted at once; it starts on. Turned off, the paint is only
    // filed as work: nothing stands on it.
    await tryCommand(server, `gamemode creative ${grounded.name}`);
    await settle(5);
    await waitForButton(client, COMPLETE, true);
    await pressButton(client, "Residential");
    await pressButton(client, COMPLETE);
    const before = new Set((await held()).map(district => district.id));
    await dab(spot(26));
    await putCardAway();
    const filed = (await held()).find(district => !before.has(district.id));
    expect(filed, "the district filed as work").toBeTruthy();
    await settle(200);
    const filedNow = (await held()).find(district => district.id === filed!.id)!;
    evidence.filed = { columns: filedNow.columns.length, built: filedNow.built };
    expect(filedNow.built, "filed as work, nothing is raised by itself").toBe(0);

    // Turned on, what is painted is raised at once.
    await pressButton(client, COMPLETE);
    const known = new Set((await held()).map(district => district.id));
    const creative = { x: at.x, y: at.y, z: at.z + 42 };
    await layFloor(server, { x: creative.x - 30, z: creative.z - 30 },
      { x: creative.x + 30, z: creative.z + 30 }, at.y, "minecraft:grass_block", 6);
    await paintResidentialBlock(client, creative);
    await settle();
    await putCardAway();
    const raised = (await held()).find(district => !known.has(district.id));
    expect(raised, "the district painted to be finished").toBeTruthy();
    expect(raised!.lots, "the district has planned houses").toBeGreaterThan(0);
    let complete = raised!;
    for (let waited = 0; waited < 1200 && complete.buildings < complete.lots; waited += 40) {
      await tick.sprint(server, 40);
      complete = (await held()).find(district => district.id === raised!.id)!;
    }
    evidence.raised = complete;
    expect(complete.buildings, "all planned lot buildings stand").toBe(complete.lots);
    expect(complete.houses, "houses, not just street paving, stand").toBeGreaterThan(0);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    testInfo.attach("district-tool-evidence.json", { body: JSON.stringify(evidence, null, 2),
      contentType: "application/json" });
    await pair?.teardown(testInfo);
  }
});

function only(districts: HeldDistrict[], kind: RegExp): HeldDistrict {
  const found = districts.filter(district => kind.test(district.kind));
  expect(found.length, `one district of ${kind}`).toBe(1);
  return found[0];
}

function shared(one: HeldDistrict, other: HeldDistrict): string[] {
  return one.columns.filter(column => other.columns.includes(column));
}

// Waits for a button of the view, by its label, to show or to be gone.
async function waitForButton(client: MinecraftClient, label: string, shown: boolean) {
  const until = Date.now() + 10_000;
  while (Date.now() < until) {
    if ((await buttonLabels(client)).includes(label) === shown) {
      return;
    }
    await frames(client, 5);
  }
  throw new Error(`the ${label} button is ${shown ? "not shown" : "still shown"}`);
}

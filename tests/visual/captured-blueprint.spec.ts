import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, screen, tick, type MinecraftClient, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { cameraLookingAt } from "@izakyl/blockwright-minecraft/internal";
import { existsSync } from "node:fs";
import path from "node:path";
import { clickElement, panelElements } from "../ldlib2";
import {
  foundColonyFast, openColonyPanelViaBook, setBookGesture, waitForGroundedPlayer, type Vec,
} from "../shared/colony/colony-founding";
import { CONFIG_PATH, VisualRun } from "../shared/capture/visual-kit";
import { BUDGET } from "../shared/harness/budgets";
import { commandPos, frames, tryCommand, waitForElement } from "../shared/harness/bw-helpers";
import { seededOffThreadServer } from "../shared/harness/mod-settings";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { BLUEPRINT_MATCH, BUILDING_RECORD, CAPTURE_BLUEPRINT, RAISE_PATTERN, xyz } from "../shared/ui/blueprint-tasks";
import { clickTab } from "../shared/ui/colony-pages";
import { buttonText, settlePanel } from "../shared/ui/site-panel";
import { aimAndLeftClick } from "../shared/ui/zone-tools";

const PATTERN = "folkways_vanilla:desert/cottage";
const CAPTURE = "captured-cottage";
// A second capture of the same cottage, renamed, shared and deleted from the Blueprints page.
const SCRATCH = "scratch-cottage";
const RENAMED = "renamed-cottage";
const OFFER = "offer:folkways_core:capture_blueprint";
const PAGE = "folkways.blueprints";
const DAMAGE_CONTROL = "folkways.build.auto_damage_control";
const KEY_END = 269;
const KEY_BACKSPACE = 259;

// Supplies the marked box directly and hands it to the capture offer, as using the book on a box marked with it does:
// the offer's own page opens, asking the blueprint's name.
const OFFER_CAPTURE = defineTask<{ min: Vec; max: Vec }, boolean>({
  name: "folkways.visual.offer-capture", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.BookTools",
      "io.github.izakyl.folkways.core.front.client.ZoneSelection", "net.minecraft.core.BlockPos"],
    body: `
var args = Args.of(ctx);
BookTools.choose("${OFFER}");
var box = ZoneSelection.class.getDeclaredMethod("setBox", BlockPos.class, BlockPos.class);
box.setAccessible(true);
box.invoke(null, args.blockPos("min"), args.blockPos("max"));
return BookTools.handTo("${OFFER}");
`,
  }),
});

test("capture place and build a scripted blueprint on camera", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("captured-blueprint");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      config: CONFIG_PATH,
      server: {
        trace: tracePath("visual", "captured-blueprint-server"),
        instance: seededOffThreadServer(`visual-captured-blueprint-server-${runId}`),
      },
      client: { trace: tracePath("visual", "captured-blueprint-client"), instance: `visual-captured-blueprint-client-${runId}` },
    });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const playerName = grounded.name;
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    await tryCommand(server, `op ${playerName}`);
    const founding = await foundColonyFast(server, client, playerName, { origin, residentCount: 1 });
    const colony = String(founding.evidence.colonyId);
    await tryCommand(server, `gamemode creative ${playerName}`);
    await tick.sprint(server, 5);

    const sourceCenter = { x: origin.x + 24, y: origin.y, z: origin.z - 24 };
    const destination = { x: origin.x - 24, y: origin.y, z: origin.z - 24 };
    await preparePlot(server, sourceCenter);
    await preparePlot(server, destination);

    const min = { x: sourceCenter.x - 6, y: sourceCenter.y, z: sourceCenter.z - 6 };
    const max = { x: sourceCenter.x + 6, y: sourceCenter.y, z: sourceCenter.z + 6 };
    await client.run(RAISE_PATTERN, { colony, pattern: PATTERN, min: xyz(min), max: xyz(max) });
    const sourceKey = `pattern:${PATTERN}`;
    await expect.poll(async () => {
      await tick.sprint(server, 20);
      return (await server.run(BUILDING_RECORD, { colony, source: sourceKey }))?.ledger ?? 0;
    }, { timeout: 60_000, message: "the pattern completed and registered its fittings" }).toBeGreaterThan(0);
    const source = (await server.run(BUILDING_RECORD, { colony, source: sourceKey }))!;
    expect(source.problems).toEqual([]);
    await run.shot(client, "01-captured-source", {
      subject: "The completed cottage whose pattern has run its on_built script",
      worldState: source,
      camera: buildingCamera(sourceCenter),
      hard: true,
    });

    // The capture offer's own page, over the completed building's box: its name typed, then Capture pressed.
    expect(await client.run(OFFER_CAPTURE, { min: source.min, max: source.max }), "the box goes to the capture offer")
      .toBe(true);
    await waitForElement(client, { id: "folkways.blueprints.capture.confirm" }, { timeoutMs: 8_000 });
    await retype(client, "folkways.blueprints.capture.name", CAPTURE, "blueprint".length);
    await input.move(client, { x: 0, y: 0 });
    await run.shot(client, "01b-capture-offer", {
      subject: "The capture offer over a marked box: a hint, the blueprint's name typed in, and Capture blueprint",
      worldState: { min: source.min, max: source.max, name: CAPTURE },
      hard: true,
    });
    await clickElement(client, { id: "folkways.blueprints.capture.confirm" });
    await settlePanel(server, client);
    const shelf = path.join(server.instance.instanceDir, "folkways", "blueprint");
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      return existsSync(path.join(shelf, CAPTURE + ".nbt")) && existsSync(path.join(shelf, CAPTURE + ".star"));
    }, { timeout: 30_000, message: "the capture saved the structure and its on_built source" }).toBe(true);
    await screen.dismiss(client);
    await client.run(CAPTURE_BLUEPRINT, { colony, name: SCRATCH, min: xyz(source.min), max: xyz(source.max) });
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      return existsSync(path.join(shelf, SCRATCH + ".nbt"));
    }, { timeout: 30_000, message: "the second capture saved its structure" }).toBe(true);

    await blueprintsPage(server, client, run, playerName, founding.standBlock);

    await setBookGesture(server, client, playerName, "point");
    await input.key(client, { keyCode: 86, action: "press" });
    await input.key(client, { keyCode: 86, action: "release" });
    await screen.waitFor(client, "OverheadScreen");
    await screen.clickWidget(client, { label: "Buildings" });
    await frames(client, 5);
    await screen.clickWidget(client, { label: "Blueprints" });
    const entry = "folkways.blueprints.entry.local.blueprint." + CAPTURE;
    await waitForElement(client, { id: entry }, { timeoutMs: 8_000 });
    await clickElement(client, { id: entry }, { scrollIntoView: true });
    await frames(client, 5);
    // V leaves the view from above holding the blueprint; Escape there would let it go first.
    await input.key(client, { keyCode: 86, action: "press" });
    await input.key(client, { keyCode: 86, action: "release" });
    await settlePanel(server, client);

    const floor = { ...destination, y: destination.y - 1 };
    const feet = { x: destination.x + 0.5, y: destination.y, z: destination.z + 13.5 };
    const eye = { ...feet, y: feet.y + 1.62 };
    const aim = cameraLookingAt(eye, { x: floor.x + 0.5, y: floor.y + 1, z: floor.z + 0.5 });
    await tryCommand(server, `tp ${playerName} ${feet.x} ${feet.y} ${feet.z} ${aim.yaw} ${aim.pitch}`);
    await tick.sprint(server, 3);
    await frames(client, 20);
    await run.shot(client, "02-captured-ghost", {
      subject: "The captured cottage held as a blueprint over a different plot",
      worldState: { destination },
      camera: buildingCamera(destination),
      hard: true,
    });

    await aimAndLeftClick(server, client, playerName, feet, floor);
    await waitForElement(client, { id: "folkways.blueprint.handoff.raise" }, { timeoutMs: 8_000 });
    await clickElement(client, { id: "folkways.blueprint.handoff.air" });
    await input.move(client, { x: 0, y: 0 });
    expect(await buttonText(client, DAMAGE_CONTROL)).toBe("Auto damage control: On");
    await run.shot(client, "02b-handoff-damage-control-on", {
      subject: "The blueprint handoff page: site name, air excavated, Auto damage control on, Confirm and Raise",
      worldState: { damageControl: true },
      hard: true,
    });
    await clickElement(client, { id: DAMAGE_CONTROL });
    await frames(client, 3);
    await input.move(client, { x: 0, y: 0 });
    expect(await buttonText(client, DAMAGE_CONTROL)).toBe("Auto damage control: Off");
    await run.shot(client, "02c-handoff-damage-control-off", {
      subject: "The blueprint handoff page with Auto damage control turned off",
      worldState: { damageControl: false },
      hard: true,
    });
    await clickElement(client, { id: DAMAGE_CONTROL });
    await frames(client, 3);
    expect(await buttonText(client, DAMAGE_CONTROL)).toBe("Auto damage control: On");
    await clickElement(client, { id: "folkways.blueprint.handoff.raise" });
    await settlePanel(server, client);

    const placedKey = `blueprint:local:blueprint/${CAPTURE}`;
    await expect.poll(async () => {
      await tick.sprint(server, 20);
      return (await server.run(BUILDING_RECORD, { colony, source: placedKey }))?.ledger ?? 0;
    }, { timeout: 60_000, message: "the captured blueprint ran its script after being raised" }).toBeGreaterThan(0);
    const placed = (await server.run(BUILDING_RECORD, { colony, source: placedKey }))!;
    expect(placed.problems).toEqual([]);
    expect(placed.anchor).not.toEqual(source.anchor);
    expect(Math.abs(placed.anchor.x - destination.x)).toBeLessThan(12);
    expect(Math.abs(placed.anchor.z - destination.z)).toBeLessThan(12);
    const match = await server.run(BLUEPRINT_MATCH, { name: CAPTURE, anchor: xyz(placed.anchor), excavate: true, exactState: true });
    expect(match.cells).toBeGreaterThan(0);
    expect(match.mismatches, "every captured cell including excavated air matches").toEqual([]);
    await run.shot(client, "03-captured-built", {
      subject: "The captured cottage raised elsewhere, with matching cells and a nonempty building ledger",
      worldState: { ...placed, matched: match.cells },
      camera: buildingCamera(destination),
      hard: true,
    });
    run.expectTaken(["01-captured-source", "01b-capture-offer", "01c-blueprints-page", "01d-blueprints-renamed",
      "01e-blueprints-shared", "01f-blueprints-delete-armed", "01g-blueprints-deleted", "02-captured-ghost",
      "02b-handoff-damage-control-on", "02c-handoff-damage-control-off", "03-captured-built"]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

// Clears a text field by its known length and types the value; no Enter, which would press the page's confirm.
async function retype(client: MinecraftClient, token: string, value: string, clear: number) {
  await clickElement(client, { id: token }, { scrollIntoView: true });
  await input.key(client, { keyCode: KEY_END });
  for (let at = 0; at < clear; at++) await input.key(client, { keyCode: KEY_BACKSPACE });
  await input.key(client, { text: value });
  await frames(client, 3);
}

function entryToken(name: string) {
  return `${PAGE}.entry.local.blueprint.${name}`;
}

async function present(client: MinecraftClient, token: string) {
  return (await panelElements(client)).some(element => element.id === token && element.displayed !== false);
}

// The book's Blueprints page with a blueprint selected: its preview and size beside it, and Pick up, Rename, Share
// and Delete under the list. The second capture is renamed, shared and deleted with Delete's two presses.
async function blueprintsPage(server: MinecraftServer, client: MinecraftClient, run: VisualRun, playerName: string,
  standBlock: Vec) {
  await openColonyPanelViaBook(server, client, playerName, standBlock);
  await clickTab(client, "folkways.tab.blueprints");
  await waitForElement(client, { id: entryToken(SCRATCH) }, { timeoutMs: 8_000 });
  await clickElement(client, { id: entryToken(SCRATCH) }, { scrollIntoView: true });
  await waitForElement(client, { id: `${PAGE}.rename` }, { timeoutMs: 8_000 });
  for (const action of ["pick_up", "rename", "share", "delete"]) {
    expect(await present(client, `${PAGE}.${action}`), `the page offers ${action} for a blueprint of one's own`)
      .toBe(true);
  }
  await input.move(client, { x: 0, y: 0 });
  await run.shot(client, "01c-blueprints-page", {
    subject: "The Blueprints page: the shelf's blueprints, the selected one's preview, size and blocks, and Pick up, "
      + "Rename, Share with colony and Delete",
    worldState: { selected: SCRATCH },
    hard: true,
  });

  await retype(client, `${PAGE}.rename.name`, RENAMED, 0);
  await clickElement(client, { id: `${PAGE}.rename` });
  await expect.poll(async () => {
    await tick.sprint(server, 5);
    await frames(client, 3);
    return await present(client, entryToken(RENAMED)) && !(await present(client, entryToken(SCRATCH)));
  }, { timeout: 15_000, message: "Rename files the blueprint under its new name" }).toBe(true);
  await clickElement(client, { id: entryToken(RENAMED) }, { scrollIntoView: true });
  await frames(client, 3);
  await input.move(client, { x: 0, y: 0 });
  await run.shot(client, "01d-blueprints-renamed", {
    subject: "The Blueprints page after Rename: the second capture listed and previewed under its new name",
    worldState: { renamed: RENAMED },
    hard: true,
  });

  await clickElement(client, { id: `${PAGE}.share` });
  await expect.poll(async () => {
    await tick.sprint(server, 5);
    await frames(client, 3);
    return present(client, `${PAGE}.unshare`);
  }, { timeout: 15_000, message: "Share turns into Stop sharing once the colony has the blueprint" }).toBe(true);
  await input.move(client, { x: 0, y: 0 });
  await run.shot(client, "01e-blueprints-shared", {
    subject: "The Blueprints page after Share with colony: the button now reads Stop sharing",
    worldState: { shared: RENAMED },
    hard: true,
  });

  await clickElement(client, { id: `${PAGE}.delete` });
  await frames(client, 2);
  await input.move(client, { x: 0, y: 0 });
  await run.shot(client, "01f-blueprints-delete-armed", {
    subject: "Delete pressed once: the button asks to be pressed again to confirm",
    worldState: { armed: RENAMED },
    hard: true,
  });
  // The first press stays armed for three seconds; a shot slower than that leaves the next press arming it again.
  for (let press = 0; press < 3 && await present(client, entryToken(RENAMED)); press++) {
    await clickElement(client, { id: `${PAGE}.delete` });
    await tick.sprint(server, 5);
    await frames(client, 5);
  }
  await expect.poll(async () => {
    await tick.sprint(server, 5);
    await frames(client, 3);
    return present(client, entryToken(RENAMED));
  }, { timeout: 15_000, message: "Delete's second press removes the blueprint from the shelf" }).toBe(false);
  await clickElement(client, { id: entryToken(CAPTURE) }, { scrollIntoView: true });
  await frames(client, 3);
  await input.move(client, { x: 0, y: 0 });
  await run.shot(client, "01g-blueprints-deleted", {
    subject: "The Blueprints page after Delete: only the first capture is left on the shelf",
    worldState: { left: CAPTURE },
    hard: true,
  });
  await screen.dismiss(client);
  await tick.sprint(server, 3);
}

async function preparePlot(server: MinecraftServer, at: Vec) {
  const min = { x: at.x - 12, y: at.y, z: at.z - 12 };
  const max = { x: at.x + 12, y: at.y + 24, z: at.z + 12 };
  await tryCommand(server, `fill ${commandPos(min)} ${commandPos(max)} minecraft:air`);
  // The visual world's flat surface may be directly at the minimum build height.
  await tryCommand(server, `fill ${commandPos({ ...min, y: at.y - 1 })} ${commandPos({ ...max, y: at.y - 1 })} minecraft:smooth_stone`);
  await tick.sprint(server, 3);
}

function buildingCamera(center: Vec) {
  const eye = { x: center.x - 17, y: center.y + 13, z: center.z + 18 };
  const target = { ...center, y: center.y + 4 };
  return { dimension: "minecraft:overworld", position: eye, ...cameraLookingAt(eye, target), fov: 65 };
}

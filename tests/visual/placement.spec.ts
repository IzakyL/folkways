import { launchPair, type E2EPair } from "../shared/harness/pair";
import { expect, test } from "@playwright/test";
import { defineTask, javaTask, input, screen, tick, world, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { cameraLookingAt } from "@izakyl/blockwright-minecraft/internal";
import { copyFileSync, mkdirSync } from "node:fs";
import path from "node:path";
import { clickElement } from "../ldlib2";
import { chooseBookTool, foundColonyFast, setBookGesture, waitForGroundedPlayer, type Vec } from "../shared/colony/colony-founding";
import { aimAndLeftClick, markBox, useBook } from "../shared/ui/zone-tools";
import { HANDOFF_CONFIRM, schematicSpec } from "../shared/ui/schematic-tools";
import { BLUEPRINT_MATCH, BLUEPRINT_ORDER, BUILDING_RECORD, RAISE_BLUEPRINT, SITE_PLACARD, xyz } from "../shared/ui/blueprint-tasks";
import { settlePanel } from "../shared/ui/site-panel";
import { CONFIG_PATH, VisualRun } from "../shared/capture/visual-kit";
import { LayoutProbe } from "../shared/capture/layout-lint";
import { tracePath } from "../shared/harness/out-paths";
import { seededOffThreadServer } from "../shared/harness/mod-settings";
import { BUDGET } from "../shared/harness/budgets";
import { clickUnverified, commandPos, frames, safeAction, tryCommand, waitForElement } from "../shared/harness/bw-helpers";
import { newRunId } from "../shared/harness/run-id";

const BOOK_ITEM = "folkways_core:colony_book";
const RESIDENT_COUNT = 2;
const OFFER = "offer:folkways_core:draft";
const CHOOSE = "folkways.draft.choose";
const PATTERN = "folkways.draft.pattern.folkways_vanilla.terraced_field";
const BUILD = "folkways.draft.confirm";

const GHOSTS = defineTask<void, number>({
  name: "folkways.visual.placement.ghosts", side: "client",
  source: javaTask({ body: `
var preview = Class.forName("io.github.izakyl.folkways.core.front.client.ShapePreview");
var ghosts = preview.getDeclaredField("ghosts"); ghosts.setAccessible(true);
return ((List<?>) ghosts.get(null)).size();
` }),
});
const CONNECTED_FENCE = defineTask<void, boolean>({
  name: "folkways.visual.placement.connectedFence", side: "client",
  source: javaTask({ body: `
var preview = Class.forName("io.github.izakyl.folkways.core.front.client.ShapePreview");
var ghosts = preview.getDeclaredField("ghosts"); ghosts.setAccessible(true);
for (Object ghost : (List<?>) ghosts.get(null)) {
    var state = (net.minecraft.world.level.block.state.BlockState) ghost.getClass().getMethod("state").invoke(ghost);
    if (state.is(net.minecraft.world.level.block.Blocks.SPRUCE_FENCE)
        && (state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.NORTH)
            || state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.EAST)
            || state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SOUTH)
            || state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WEST))) {
        return true;
    }
}
return false;
` }),
});
const HUT = "folkways.blueprints.entry.local.blueprint.hut";
const HANDOFF_WINDOW = "folkways.window.blueprint_handoff";
const HUT_ASSET = "tests/shared/assets/ghost-hut.nbt";

// The two ways a build is set down: a pattern drawn over a marked box, previewed out in the world before it is
// built; and a blueprint off the shelf, carried on the book, standing where the player aims and set down by a click.
test("placing patterns and blueprints on camera", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("placement");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      config: CONFIG_PATH,
      server: { trace: tracePath("visual", "placement-server"), instance: seededOffThreadServer(`visual-placement-server-${runId}`) },
      client: { trace: tracePath("visual", "placement-client"), instance: `visual-placement-client-${runId}` },
    });
    const { server, client } = pair;
    const probe = new LayoutProbe(client);

    const grounded = await waitForGroundedPlayer(server);
    const playerName = grounded.name;
    const origin: Vec = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    await tryCommand(server, `op ${playerName}`);
    const founding = await foundColonyFast(server, client, playerName, { origin, residentCount: RESIDENT_COUNT });
    run.note("colony", { origin, residents: founding.residents, stand: founding.standBlock });

    // ── a pattern over a marked box ──────────────────────────────────────────────────────────────────────────
    const min: Vec = { x: origin.x + 4, y: origin.y - 1, z: origin.z - 16 };
    const max: Vec = { x: origin.x + 12, y: origin.y + 3, z: origin.z - 8 };
    await clearPlot(server, { ...min, x: min.x - 2, z: min.z - 2 }, { ...max, x: max.x + 2, z: max.z + 2 });
    await holdBook(server, playerName);
    await chooseBookTool(server, client, OFFER);
    // The far corner hangs in the air: a glass post stands up to it for it to be clicked on, and is gone after.
    const post = { ...max, y: origin.y };
    await tryCommand(server, `fill ${commandPos(post)} ${commandPos(max)} minecraft:glass`);
    const standAt = { x: min.x - 1.5, y: origin.y, z: max.z + 2.5 };
    const marked = await markBox(server, client, playerName, standAt, min, max);
    await tryCommand(server, `fill ${commandPos(post)} ${commandPos(max)} minecraft:air`);
    await tick.sprint(server, 3);
    run.note("marked", marked.marked);

    await useBook(client);
    await settlePanel(server, client);
    await waitForElement(client, { id: CHOOSE }, { timeoutMs: 8_000 });
    await clickElement(client, { id: CHOOSE });
    await settlePanel(server, client);
    await waitForElement(client, { id: "folkways.draft.search" }, { timeoutMs: 8_000 });
    await run.shot(client, "01-pattern-list", {
      subject: "A box is marked: the book offers the patterns that can be drawn in it",
      worldState: { min, max }, hard: true,
    });
    await run.lint(probe, "window:pattern-list");

    await clickElement(client, { id: "folkways.draft.search" });
    await input.key(client, { text: "Terraced Field" });
    await settlePanel(server, client);
    await clickElement(client, { id: PATTERN }, { scrollIntoView: true });
    await settlePanel(server, client);
    await waitForElement(client, { id: BUILD }, { timeoutMs: 8_000 });
    await expect.poll(async () => {
      await settlePanel(server, client);
      return client.run(CONNECTED_FENCE);
    }, { timeout: 8_000, message: "the pattern preview has connected fences" }).toBe(true);
    await run.shot(client, "02-pattern-knobs", {
      subject: "A pattern picked: its knobs and its automatic preview before anything is built",
      worldState: { pattern: PATTERN }, hard: true,
    });
    await run.lint(probe, "window:pattern-knobs");

    await expect.poll(async () => {
      await settlePanel(server, client);
      return client.run(GHOSTS);
    }, { timeout: 8_000, message: "the pattern is previewed automatically" }).toBeGreaterThan(0);
    const eye = { x: max.x + 6, y: max.y + 8, z: max.z + 6 };
    const middle = { x: (min.x + max.x) / 2, y: min.y, z: (min.z + max.z) / 2 };
    await run.shot(client, "03-pattern-preview", {
      subject: "The pattern previewed out in the world, nothing filed yet",
      worldState: { min, max },
      camera: { dimension: "minecraft:overworld", position: eye, ...cameraLookingAt(eye, middle), fov: 70 },
      hard: true,
    });

    await waitForElement(client, { id: BUILD }, { timeoutMs: 8_000 });
    await run.shot(client, "04-pattern-confirm", {
      subject: "The same inspector on the previewed pattern, which can now be built",
      worldState: {}, hard: true,
    });
    await run.lint(probe, "window:pattern-confirm");
    await clickUnverified(client, { id: BUILD });
    await settlePanel(server, client);
    await safeAction(() => screen.dismiss(client));
    await tick.sprint(server, 100);
    await run.shot(client, "05-pattern-site", {
      subject: "The pattern built: a site filed where the preview stood",
      worldState: { min, max },
      camera: { dimension: "minecraft:overworld", position: eye, ...cameraLookingAt(eye, middle), fov: 70 },
      hard: true,
    });

    // ── a blueprint off the shelf ────────────────────────────────────────────────────────────────────────────
    const shelf = path.join((server as any).instance.instanceDir, "folkways", "blueprint");
    mkdirSync(shelf, { recursive: true });
    copyFileSync(HUT_ASSET, path.join(shelf, "hut.nbt"));
    await world.command(server, "reload");
    await tick.sprint(server, 20);
    const corner: Vec = { x: origin.x - 14, y: origin.y - 1, z: origin.z - 14 };
    await clearPlot(server, { ...corner, x: corner.x - 2, z: corner.z - 2 }, { x: corner.x + 10, y: origin.y + 8, z: corner.z + 10 });
    await holdBook(server, playerName);
    await setBookGesture(server, client, playerName, "point");

    await input.key(client, { keyCode: 86, action: "press" });
    await input.key(client, { keyCode: 86, action: "release" });
    await screen.waitFor(client, "OverheadScreen");
    await screen.clickWidget(client, { label: "Buildings" });
    await frames(client, 5);
    await screen.clickWidget(client, { label: "Blueprints" });
    await waitForElement(client, { id: "folkways.blueprints.search" }, { timeoutMs: 8_000 });
    await settlePanel(server, client);
    await run.shot(client, "06-blueprint-shelf", {
      subject: "The blueprint shelf: files from the server's and the player's own folkways/blueprint folders",
      worldState: { file: "hut.nbt" }, hard: true,
    });
    await run.lint(probe, "window:blueprint-shelf");

    await clickElement(client, { id: HUT }, { scrollIntoView: true });
    await screen.waitFor(client, "OverheadScreen");
    // Escape would discard the held blueprint. V leaves the camera without letting go of it.
    await input.key(client, { keyCode: 86, action: "press" });
    await input.key(client, { keyCode: 86, action: "release" });
    await settlePanel(server, client);
    await tryCommand(server, `gamemode creative ${playerName}`);
    const feet = { x: corner.x + 3.5, y: origin.y, z: corner.z + 12.5 };
    const aimEye = { x: feet.x, y: feet.y + 1.62, z: feet.z };
    const aim = cameraLookingAt(aimEye, { x: corner.x + 0.5, y: corner.y + 1, z: corner.z + 0.5 });
    await tryCommand(server, `tp ${playerName} ${feet.x} ${feet.y} ${feet.z} ${aim.yaw} ${aim.pitch}`);
    await tick.sprint(server, 3);
    await safeAction(() => frames(client, 20));
    await run.shot(client, "07-blueprint-ghost", {
      subject: "The hut carried on the book: its ghost stands where the player aims",
      worldState: { corner }, hard: true,
    });

    await aimAndLeftClick(server, client, playerName, feet, corner);
    await waitForElement(client, { id: HANDOFF_WINDOW }, { timeoutMs: 8_000 });
    await settlePanel(server, client);
    await run.shot(client, "08-blueprint-handoff", {
      subject: "Set down: the hand-off window, to place the build order or raise it at once",
      worldState: { corner }, hard: true,
    });
    await run.lint(probe, "window:blueprint-handoff");

    await clickElement(client, { id: HANDOFF_CONFIRM });
    await settlePanel(server, client);
    await safeAction(() => screen.dismiss(client));
    await tryCommand(server, `gamemode survival ${playerName}`);
    await tick.sprint(server, 10);
    const colony = String(founding.evidence.colonyId);
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      return (await server.run(BLUEPRINT_ORDER, { colony })).order;
    }, { timeout: 30_000, message: "the hut handoff filed a build order" }).not.toBeNull();
    const { anchor, id } = (await server.run(BLUEPRINT_ORDER, { colony })).order!;
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      await frames(client, 10);
      return client.run(SITE_PLACARD, { id });
    }, { timeout: 30_000, message: "the filed hut has a site placard" }).toBe(true);
    const siteEye = { x: corner.x + 12, y: origin.y + 8, z: corner.z + 12 };
    await run.shot(client, "09-blueprint-site", {
      subject: "The hut ordered: its site stands where it was set down",
      worldState: { corner },
      camera: { dimension: "minecraft:overworld", position: siteEye, ...cameraLookingAt(siteEye, { x: corner.x + 3, y: corner.y, z: corner.z + 3 }), fov: 70 },
      hard: true,
    });

    // Send the creative handoff for the same filed site after recording its unbuilt state.
    await tryCommand(server, `gamemode creative ${playerName}`);
    await tick.sprint(server, 3);
    await client.run(RAISE_BLUEPRINT, { colony, name: "hut", anchor: xyz(anchor) });
    await expect.poll(async () => {
      await tick.sprint(server, 20);
      return (await server.run(BUILDING_RECORD, { colony, source: "blueprint:local:blueprint/hut" }))?.anchor;
    }, { timeout: 60_000, message: "the hut was raised at the filed site" }).toEqual(anchor);
    await expect.poll(async () => {
      await tick.sprint(server, 20);
      return (await server.run(BLUEPRINT_ORDER, { colony })).order;
    }, { timeout: 30_000, message: "the completed hut has no remaining site or placard" }).toBeNull();
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      await frames(client, 10);
      return client.run(SITE_PLACARD, { id });
    }, { timeout: 30_000, message: "the completed hut placard disappeared from the client" }).toBe(false);
    const match = await server.run(BLUEPRINT_MATCH, { name: "hut", anchor: xyz(anchor), excavate: false, exactState: false });
    expect(match.cells).toBe(schematicSpec(HUT_ASSET).cells.length);
    expect(match.mismatches, "every hut blueprint cell matches").toEqual([]);
    await run.shot(client, "10-blueprint-built", {
      subject: "The hut completed at its ordered site",
      worldState: { anchor, cells: match.cells },
      camera: { dimension: "minecraft:overworld", position: siteEye, ...cameraLookingAt(siteEye, { x: corner.x + 3, y: corner.y, z: corner.z + 3 }), fov: 70 },
      hard: true,
    });

    run.expectTaken(["01-pattern-list", "02-pattern-knobs", "03-pattern-preview", "04-pattern-confirm", "05-pattern-site",
      "06-blueprint-shelf", "07-blueprint-ghost", "08-blueprint-handoff", "09-blueprint-site", "10-blueprint-built"]);
    run.expectLinted(["window:pattern-list", "window:pattern-knobs", "window:pattern-confirm",
      "window:blueprint-shelf", "window:blueprint-handoff"]);
    run.expectLintClean();
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

// Air above a smooth stone floor two blocks deep: the pattern looks for ground under the floor it is marked on.
async function clearPlot(server: MinecraftServer, min: Vec, max: Vec) {
  await tryCommand(server, `fill ${commandPos(min)} ${commandPos(max)} minecraft:air`);
  for (const dy of [0, 1]) {
    await tryCommand(server, `fill ${commandPos({ ...min, y: min.y - dy })} ${commandPos({ ...max, y: min.y - dy })} minecraft:smooth_stone`);
  }
  await tick.sprint(server, 3);
}

async function holdBook(server: MinecraftServer, playerName: string) {
  await tryCommand(server, `item replace entity ${playerName} weapon.mainhand with ${BOOK_ITEM}`);
  await tick.sprint(server, 3);
}

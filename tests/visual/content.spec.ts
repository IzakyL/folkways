import { expect, test } from "@playwright/test";
import { camera, defineTask, javaTask, input, player, screen, tick, world, type MinecraftClient, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements, waitForElement } from "../ldlib2";
import { pickViaSelector, waitForGroundedPlayer, type Vec } from "../shared/colony/colony-founding";
import { CONFIG_PATH, VisualRun } from "../shared/capture/visual-kit";
import { QUIET_TOASTS, SET_GUI_SCALE } from "../shared/capture/ponder";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { tracePath } from "../shared/harness/out-paths";
import { BUDGET } from "../shared/harness/budgets";
import { commandPos, frames } from "../shared/harness/bw-helpers";
import { newRunId } from "../shared/harness/run-id";

// Airline's mods plus Create Aeronautics, whose bundled Simulated registers the control hub blocks.
const PROFILE = `${CONFIG_PATH}#content`;
const BLOCKS = [
  { id: "folkways_airline:airport_tower", state: "[facing=north]" },
  { id: "folkways_core:anonymous_typewriter", state: "[facing=north]" },
  { id: "folkways_core:control_terminal", state: "[facing=up]" },
  { id: "folkways_vanilla:creative_supply_box", state: "" },
];
const ITEMS = [
  "folkways_core:colony_book",
  ...BLOCKS.filter(block => block.id !== "folkways_core:control_terminal").map(block => block.id),
];
const MAX_GUI_SCALE = defineTask<void, number>({
  name: "folkways.visual.content.max-gui-scale", side: "client",
  source: javaTask({ imports: ["net.minecraft.client.Minecraft"], body: `
var minecraft = (Minecraft)ctx.client();
int previous = minecraft.options.guiScale().get();
minecraft.options.guiScale().set(0); // Auto uses the largest scale allowed by the window.
minecraft.resizeDisplay();
return previous;
` }),
});
const HOTBAR_SLOT_CENTER = defineTask<void, { x: number; y: number }>({
  name: "folkways.visual.content.hotbar-slot-center", side: "client",
  source: javaTask({ imports: ["net.minecraft.client.Minecraft", "net.minecraft.client.gui.screens.inventory.InventoryScreen"], body: `
var inventory = (InventoryScreen)((Minecraft)ctx.client()).screen;
var slot = inventory.getMenu().getSlot(36); // InventoryMenu's first hotbar slot.
return Map.of("x", inventory.getGuiLeft() + slot.x + 8, "y", inventory.getGuiTop() + slot.y + 8);
` }),
});
const HOVERED_ITEM = defineTask<void, { id: string; tooltip: string[] }>({
  name: "folkways.visual.content.hovered-item", side: "client",
  source: javaTask({ imports: [
    "net.minecraft.client.Minecraft", "net.minecraft.client.gui.screens.Screen",
    "net.minecraft.client.gui.screens.inventory.InventoryScreen", "net.minecraft.core.registries.BuiltInRegistries",
  ], body: `
var minecraft = (Minecraft)ctx.client();
var inventory = (InventoryScreen)minecraft.screen;
var slot = inventory.getSlotUnderMouse();
if (slot != inventory.getMenu().getSlot(36) || !slot.hasItem()) return Map.of("id", "", "tooltip", List.of());
var stack = slot.getItem();
return Map.of("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
    "tooltip", Screen.getTooltipFromItem(minecraft, stack).stream().map(line -> line.getString()).toList());
` }),
});
const MODE = "folkways.supply.mode";
const ALLOWLIST = "folkways.supply.whitelist";
const shortId = (id: string) => id.split(":")[1];

test("mod items, blocks and creative supply box on camera", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("content");
  run.note("profile", PROFILE);
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      config: PROFILE,
      server: { trace: tracePath("visual", "content-server"), instance: `visual-content-server-${runId}` },
      client: { trace: tracePath("visual", "content-client"), instance: `visual-content-client-${runId}` },
    });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const name = grounded.name;
    const origin = { x: Math.floor(grounded.pos.x), y: Math.round(grounded.pos.y), z: Math.floor(grounded.pos.z) };
    await world.command(server, "difficulty peaceful");
    await world.command(server, "gamerule doMobSpawning false");
    await world.command(server, "gamerule doDaylightCycle false");
    await world.command(server, "time set noon");
    await world.command(server, `gamemode survival ${name}`);
    await tick.sprint(server, 5);
    await client.run(QUIET_TOASTS);

    // A normal inventory, with one subject in the same hotbar slot for every shot.
    const previousScale = await client.run(MAX_GUI_SCALE);
    try {
      await input.key(client, { keybind: "key.inventory", action: "press" });
      await input.key(client, { keybind: "key.inventory", action: "release" });
      await expect.poll(async () => (await screen.current(client))?.className).toMatch(/InventoryScreen/);
      await input.move(client, await client.run(HOTBAR_SLOT_CENTER));
      for (const id of ITEMS) {
        await world.command(server, `item replace entity ${name} hotbar.0 with ${id}`);
        await tick.sprint(server, 5);
        await frames(client, 5);
        await expect.poll(async () => (await client.run(HOVERED_ITEM)).id).toBe(id);
        const { tooltip } = await client.run(HOVERED_ITEM);
        expect(tooltip[0]).toBeTruthy();
        expect(tooltip[0]).not.toMatch(/item\.folkways|block\.folkways/);
        await run.shot(client, `item-${shortId(id)}`, {
          subject: `Inventory icon: ${id}`, worldState: { item: id, slot: "hotbar.0", tooltip },
        });
      }
      await screen.dismiss(client);
    } finally {
      await client.run(SET_GUI_SCALE, { scale: previousScale });
    }
    await world.command(server, `item replace entity ${name} hotbar.0 with minecraft:air`);
    await world.command(server, `gamemode creative ${name}`);

    // Space the blocks apart so both diagonal views are unobstructed, even for the block entity renderers.
    const positions = BLOCKS.map((_, index) => ({ ...origin, x: origin.x + 6 + index * 8, z: origin.z + 6 }));
    for (const [index, block] of BLOCKS.entries()) {
      const at = positions[index];
      await world.command(server, `setblock ${commandPos(at)} ${block.id}${block.state}`);
      expect((await world.block(server, at)).id).toBe(block.id);
    }
    await tick.sprint(server, 20);
    for (const [index, block] of BLOCKS.entries()) {
      const at = positions[index];
      await standBeside(server, name, at);
      // Give the client time to receive the block entity and build its render state before taking the camera away.
      await tick.sprint(server, 20);
      await frames(client, 20);
      const views = camera.forBounds({ min: at, max: at }, "iso", { dimension: "minecraft:overworld", fov: 40 });
      for (const { label, ...pose } of views.filter(view => ["south-west", "north-east"].includes(view.label))) {
        await run.shot(client, `block-${shortId(block.id)}-${label}`, {
          subject: `World block: ${block.id}, ${label}`,
          worldState: { block: block.id, state: block.state, at },
          camera: pose,
        });
      }
    }

    const box = positions[positions.length - 1];
    await openSupply(server, client, box);
    await supplyShot(run, client, "supply-all-items", "All items (default), allowlist disabled", box, false, 0);

    await clickElement(client, { id: MODE });
    await pickViaSelector(client, ALLOWLIST, "minecraft:wheat", "*minecraft:wheat");
    await supplyShot(run, client, "supply-allowlist-edited", "Allowlist only, one rule before saving", box, true, 1);

    await clickElement(client, { id: "folkways.supply.save" });
    await tick.sprint(server, 10);
    await expect.poll(async () => await screen.current(client)).toBeNull();
    const configured = await world.block(server, box, { nbt: true });
    expect(configured.nbt).toMatchObject({ all: expect.anything(), whitelist: ["iminecraft:wheat"] });
    expect((configured.nbt as { all: boolean | number }).all).toBeFalsy();

    await openSupply(server, client, box);
    await supplyShot(run, client, "supply-allowlist-reopened", "Allowlist only, one rule retained after save and reopen", box, true, 1);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

async function standBeside(server: MinecraftServer, name: string, at: Vec) {
  await world.command(server, `tp ${name} ${at.x + 0.5} ${at.y} ${at.z + 2.5} 180 30`);
  await tick.sprint(server, 5);
}

async function openSupply(server: MinecraftServer, client: MinecraftClient, box: Vec) {
  await player.useBlock(client, box, { face: "south" });
  await tick.sprint(server, 5);
  await waitForElement(client, { id: MODE });
}

async function supplyShot(run: VisualRun, client: MinecraftClient, shot: string, subject: string,
  box: Vec, allowlistOnly: boolean, rules: number) {
  // The allowlist button is enabled exactly when the toggle is on; the content profile uses zh_cn.
  await frames(client, 5);
  const whitelist = (await panelElements(client)).find(element => element.id === ALLOWLIST);
  expect(whitelist?.active).toBe(allowlistOnly);
  expect(whitelist?.text).toBe(`白名单：${rules} 条规则`);
  await input.move(client, { x: 0, y: 0 });
  await run.shot(client, shot, {
    subject: `Creative supply box: ${subject}`,
    worldState: { box, allowlistOnly, rules, items: rules ? ["minecraft:wheat"] : [] },
  });
}

import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { BlockwrightDriver, defineTask, javaTask, minecraft, world } from "./blockwright.mjs";

const stores = {
  drawers: "storagedrawers:oak_full_drawers_2",
  functional: "functionalstorage:oak_2",
  sophisticated: "sophisticatedstorage:chest",
  backpacks: "sophisticatedbackpacks:backpack",
};

const transfer = defineTask({
  name: "folkways.forge.storage",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.facility.api.control.Pull",
      "io.github.izakyl.folkways.core.inventory.api.port.StoreAccess",
      "io.github.izakyl.folkways.core.shell.storage.CellPort",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.registries.BuiltInRegistries",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
    ],
    body: `
var level = ctx.server().overworld();
var pos = new BlockPos(1, -60, 1);
var block = level.getBlockState(pos).getBlock();
if (BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("sophisticatedbackpacks")) {
    var pack = level.getBlockEntity(pos);
    pack.getClass().getMethod("setBackpack", ItemStack.class).invoke(pack, new ItemStack(block));
}
var port = StoreAccess.at(level, pos).orElseThrow();
if (!(port instanceof CellPort)) {
    throw new AssertionError("Missing native store for " + block);
}
var stack = new ItemStack(Items.APPLE, 12);
stack.getOrCreateTag().putInt("lot", 112);
if (!port.put(level, List.of(stack), Optional.empty(), true).done()) {
    throw new AssertionError("Failed simulated deposit");
}
var empty = port.reader(level, Optional.empty());
if (!empty.step(Integer.MAX_VALUE) || !empty.result().entries().isEmpty()) {
    throw new AssertionError("Simulated deposit changed stock");
}
if (!port.put(level, List.of(stack), Optional.empty(), false).done()) {
    throw new AssertionError("Deposit failed");
}
var wrong = stack.copy();
wrong.getOrCreateTag().putInt("lot", 113);
if (port.take(level, List.of(new Pull.Exact(wrong)), Optional.empty(), false).done()) {
    throw new AssertionError("Extracted a stack from a different lot");
}
if (!port.take(level, List.of(new Pull.Exact(stack.copyWithCount(5))), Optional.empty(), false).done()) {
    throw new AssertionError("Matching extraction failed");
}
var read = StoreAccess.at(level, pos).orElseThrow().reader(level, Optional.empty());
if (!read.step(Integer.MAX_VALUE)) throw new AssertionError("Read did not complete");
var contents = read.result().entries();
if (contents.size() != 1 || !ItemStack.isSameItemSameTags(contents.get(0).prototype(), stack)) {
    throw new AssertionError("Native contents changed identity");
}
return contents.get(0).count();
`,
  }),
});

const selected = process.argv.slice(2);
for (const profile of selected.length ? selected : Object.keys(stores)) {
  assert.ok(Object.hasOwn(stores, profile), "Unknown storage profile " + profile);
  const driver = new BlockwrightDriver();
  let game;
  try {
    game = await driver.launch("server", {
      config: "blockwright-forge.toml#storage_" + profile,
      loader: "forge",
      instance: "storage-" + randomUUID(),
      agentMod: process.env.FORGE_AGENT,
    });
    await game.waitForReady({ timeoutMs: 180_000 });
    const server = minecraft.server(game);
    await world.command(server, ["forceload add 0 0", "setblock 1 -60 1 " + stores[profile]]);
    assert.equal(await server.run(transfer), 7);
    console.log("Forge transfer passed for", profile);
  } finally {
    await game?.close();
    await driver.closeAsync();
  }
}

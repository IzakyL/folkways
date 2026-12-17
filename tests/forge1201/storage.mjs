import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { BlockwrightDriver, defineTask, javaTask, minecraft, tick, world } from "./blockwright.mjs";

const stores = {
  colossal: "colossalchests:uncolossal_chest",
  createStorage: "fxntstorage:andesite_storage_box",
  ae2: "ae2:interface",
  rs: "refinedstorage:grid",
  qio: "mekanism:qio_dashboard",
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
    var item = BuiltInRegistries.ITEM.get(BuiltInRegistries.BLOCK.getKey(block));
    pack.getClass().getMethod("setBackpack", ItemStack.class).invoke(pack, new ItemStack(item));
}
var port = StoreAccess.at(level, pos).orElseThrow();
if (!(port instanceof CellPort) && !port.getClass().getSimpleName().equals("QioPort")) {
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

const offline = defineTask({
  name: "folkways.forge.networkPort",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.inventory.api.port.StoreAccess",
      "net.minecraft.core.BlockPos",
    ],
    body: `
var level = ctx.server().overworld();
var port = StoreAccess.at(level, new BlockPos(1, -60, 1)).orElseThrow();
if (port.unavailable(level).isEmpty()) {
    throw new AssertionError("Offline storage exposed a live store");
}
return port.getClass().getSimpleName();
`,
  }),
});

const connectQio = defineTask({
  name: "folkways.forge.connectQio",
  side: "server",
  source: javaTask({
    imports: [
      "mekanism.common.lib.frequency.Frequency",
      "mekanism.common.lib.frequency.FrequencyType",
      "mekanism.common.tile.qio.TileEntityQIODashboard",
      "mekanism.common.tile.qio.TileEntityQIODriveArray",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.registries.BuiltInRegistries",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.item.ItemStack",
    ],
    body: `
var level = ctx.server().overworld();
var dashboard = (TileEntityQIODashboard) level.getBlockEntity(new BlockPos(1, -60, 1));
var array = (TileEntityQIODriveArray) level.getBlockEntity(new BlockPos(2, -60, 1));
var owner = java.util.UUID.randomUUID();
var frequency = new Frequency.FrequencyIdentity("warehouse", true);
var drive = BuiltInRegistries.ITEM.get(new ResourceLocation("mekanism:qio_drive_base"));
array.getDriveSlots().get(0).setStack(new ItemStack(drive));
for (var tile : List.of(array, dashboard)) {
    tile.setOwnerUUID(owner);
    tile.setFrequency(FrequencyType.QIO, frequency, owner);
}
return true;
`,
  }),
});

const pattern = defineTask({
  name: "folkways.forge.ae2pattern",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.item.api.ItemSpec",
      "io.github.izakyl.folkways.core.plan.api.WorkshopRecipes",
      "io.github.izakyl.folkways.core.shell.ae2.ColonyPattern",
      "io.github.izakyl.folkways.core.work.api.Amount",
      "io.github.izakyl.folkways.core.work.api.Need",
      "net.minecraft.world.item.Items",
    ],
    body: `
var level = ctx.server().overworld();
// An interface alone need not load the CPU or terminal. Force both mixin targets through Forge.
Class.forName("appeng.crafting.execution.CraftingCpuLogic");
Class.forName("appeng.menu.me.common.MEStorageMenu");
var recipe = new WorkshopRecipes.Recipe(
    List.of(new Need(ItemSpec.of(Items.OAK_LOG), 1)),
    List.of(new Amount(ItemSpec.of(Items.OAK_PLANKS), 4)));
var original = ColonyPattern.of("oak", recipe, level).orElseThrow();
var copy = ColonyPattern.DECODER.decodePattern(original.getDefinition().toStack(), level, false);
if (!original.equals(copy) || copy.getInputs().length != 1) {
    throw new AssertionError("AE2 lost a colony pattern during decoding");
}
return copy.getPrimaryOutput().amount();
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
    if (profile === "ae2" || profile === "rs") {
      assert.equal(await server.run(offline), "NetworkPort");
      if (profile === "ae2") assert.equal(await server.run(pattern), 4);
    } else if (profile === "qio") {
      assert.equal(await server.run(offline), "QioPort");
      await world.command(server, "setblock 2 -60 1 mekanism:qio_drive_array");
      await server.run(connectQio);
      await tick.step(server, 30);
      assert.equal(await server.run(transfer), 7);
    } else {
      assert.equal(await server.run(transfer), 7);
    }
    console.log("Forge storage checks passed for", profile);
  } finally {
    await game?.close();
    await driver.closeAsync();
  }
}

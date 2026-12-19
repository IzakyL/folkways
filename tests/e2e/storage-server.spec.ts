import { expect, test } from "@playwright/test";
import { defineTask, javaTask, tick, world } from "@izakyl/blockwright-minecraft";
import { withServer } from "../shared/harness/server";
import { java } from "../platforms/java";
import { createStorageBlocks, decodePattern, functionalDrawer, qio, sameStack, tagLot, tomsPrefix } from "../platforms/storage";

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

const transfer = defineTask<void, number>({
  name: "folkways.storage.transfer",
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
    var item = BuiltInRegistries.ITEM.getOptional(BuiltInRegistries.BLOCK.getKey(block)).orElseThrow();
    pack.getClass().getMethod("setBackpack", ItemStack.class).invoke(pack, new ItemStack(item));
}
var port = StoreAccess.at(level, pos).orElseThrow();
if (!(port instanceof CellPort) && !port.getClass().getSimpleName().equals("QioPort")) {
    throw new AssertionError("Missing native store for " + block);
}
var stack = new ItemStack(Items.APPLE, 12);
${tagLot("stack", 112)};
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
${tagLot("wrong", 113)};
if (port.take(level, List.of(new Pull.Exact(wrong)), Optional.empty(), false).done()) {
    throw new AssertionError("Extracted a stack from a different lot");
}
if (!port.take(level, List.of(new Pull.Exact(stack.copyWithCount(5))), Optional.empty(), false).done()) {
    throw new AssertionError("Matching extraction failed");
}
var read = StoreAccess.at(level, pos).orElseThrow().reader(level, Optional.empty());
if (!read.step(Integer.MAX_VALUE)) throw new AssertionError("Read did not complete");
var contents = read.result().entries();
if (contents.size() != 1 || !${sameStack}(contents.get(0).prototype(), stack)) {
    throw new AssertionError("Native contents changed identity");
}
return contents.get(0).count();
`,
  }),
});

const offline = defineTask<void, string>({
  name: "folkways.storage.networkPort",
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

const connectQio = defineTask<void, boolean>({
  name: "folkways.storage.connectQio",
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
var frequency = ${qio.frequency};
var drive = BuiltInRegistries.ITEM.get(${java.parseId}("mekanism:qio_drive_base"));
array.getDriveSlots().get(0).setStack(new ItemStack(drive));
for (var tile : List.of(array, dashboard)) {
    ${qio.owner};
    tile.setFrequency(FrequencyType.QIO, frequency, owner);
}
return true;
`,
  }),
});

const pattern = defineTask<void, number>({
  name: "folkways.storage.ae2pattern",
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
// An interface alone need not load the CPU or terminal. Load both mixin targets here.
Class.forName("appeng.crafting.execution.CraftingCpuLogic");
Class.forName("appeng.menu.me.common.MEStorageMenu");
var recipe = new WorkshopRecipes.Recipe(
    List.of(new Need(ItemSpec.of(Items.OAK_LOG), 1)),
    List.of(new Amount(ItemSpec.of(Items.OAK_PLANKS), 4)));
var original = ColonyPattern.of("oak", recipe, level).orElseThrow();
var copy = ${decodePattern};
if (!original.equals(copy) || copy.getInputs().length != 1) {
    throw new AssertionError("AE2 lost a colony pattern during decoding");
}
return copy.getPrimaryOutput().amount();
`,
  }),
});

for (const [name, block] of Object.entries(stores)) {
  test(`native storage access through ${block}`, async () => {
    const forge = "storage_" + name;
    const neoforge = name === "ae2" ? "ae2" : name === "rs" ? "rs2" : "storage_" + name;
    await withServer("storage-" + name, { forge, neoforge }, async server => {
      if (name === "createStorage") {
        await world.command(server, "forceload add 0 0");
        for (const box of createStorageBlocks) {
          await world.command(server, "setblock 1 -60 1 " + box);
          expect(await server.run(transfer), box).toBe(7);
        }
        return;
      }
      const placed = name === "functional" ? functionalDrawer : block;
      await world.command(server, ["forceload add 0 0", "setblock 1 -60 1 " + placed]);
      if (name === "ae2" || name === "rs") {
        expect(await server.run(offline)).toBe("NetworkPort");
        if (name === "ae2") expect(await server.run(pattern)).toBe(4);
        return;
      }
      if (name === "qio") {
        expect(await server.run(offline)).toBe("QioPort");
        await world.command(server, "setblock 2 -60 1 mekanism:qio_drive_array");
        expect(await server.run(connectQio)).toBe(true);
        await tick.step(server, 30);
      }
      expect(await server.run(transfer)).toBe(7);
    });
  });
}

const tomsMembers = defineTask<void, boolean>({
  name: "folkways.storage.tomsMembers",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.inventory.api.port.StoreAccess",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "net.minecraft.core.BlockPos",
    ],
    body: `
var level = ctx.server().overworld();
var connector = new BlockPos(1, -60, 1);
var expected = List.of(WorldPos.of(level, connector.east()), WorldPos.of(level, connector.east(2)));
for (var pos : List.of(connector, connector.north())) {
    var port = StoreAccess.at(level, pos).orElseThrow();
    var members = port.proxyMembers().orElseThrow();
    if (members.size() != expected.size() || !members.containsAll(expected)) {
        throw new AssertionError("Unexpected Tom's network members at " + pos + ": " + members);
    }
    var read = port.reader(level, Optional.empty());
    if (!read.step(1)) {
        throw new AssertionError("Proxy scanned item limits despite having no cells at " + pos);
    }
    if (!read.result().entries().isEmpty()) {
        throw new AssertionError("Proxy advertised physical stock twice at " + pos);
    }
}
return true;
`,
  }),
});

test("Tom's connector and terminal expose the same physical stores without duplicating stock", async () => {
  await withServer("storage-toms", { forge: "storage_toms", neoforge: "storage_toms" }, async server => {
    await world.command(server, [
      "forceload add 0 0",
      "setblock 2 -60 1 minecraft:barrel",
      "setblock 3 -60 1 minecraft:barrel",
      "item replace block 2 -60 1 container.0 with minecraft:apple 12",
      `setblock 1 -60 1 toms_storage:${tomsPrefix}inventory_connector`,
      `setblock 1 -60 0 toms_storage:${tomsPrefix}storage_terminal[facing=south]`,
    ]);
    await tick.step(server, 60);
    expect(await server.run(tomsMembers)).toBe(true);
  });
});

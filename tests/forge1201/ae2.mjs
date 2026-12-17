import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { BlockwrightDriver, defineTask, javaTask, minecraft, tick, world } from "./blockwright.mjs";

const driveImports = [
  "appeng.blockentity.storage.DriveBlockEntity",
  "net.minecraft.core.BlockPos",
];

const mount = defineTask({
  name: "folkways.forge.ae2.mount",
  side: "server",
  source: javaTask({
    imports: [...driveImports, "appeng.core.definitions.AEItems"],
    body: `
var level = ctx.server().overworld();
var drive = (DriveBlockEntity) level.getBlockEntity(new BlockPos(2, -60, 2));
return drive.getInternalInventory().insertItem(0, AEItems.ITEM_CELL_1K.stack(), false).isEmpty();
`,
  }),
});

const exchange = defineTask({
  name: "folkways.forge.ae2.exchange",
  side: "server",
  source: javaTask({
    imports: [
      ...driveImports,
      "appeng.api.stacks.AEItemKey",
      "appeng.api.storage.StorageCells",
      "io.github.izakyl.folkways.core.facility.api.control.Pull",
      "io.github.izakyl.folkways.core.inventory.api.port.StoreAccess",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
    ],
    body: `
var level = ctx.server().overworld();
var drive = (DriveBlockEntity) level.getBlockEntity(new BlockPos(2, -60, 2));
var left = StoreAccess.at(level, new BlockPos(1, -60, 2)).orElseThrow();
var right = StoreAccess.at(level, new BlockPos(3, -60, 2)).orElseThrow();
if (left.unavailable(level).isPresent()) throw new AssertionError(left.unavailable(level));
if (right.unavailable(level).isPresent()) throw new AssertionError(right.unavailable(level));
if (!left.identity().key().equals(right.identity().key())) throw new AssertionError("Separate grids");
var lot = new ItemStack(Items.APPLE, 12);
lot.getOrCreateTag().putInt("lot", 77);
var key = AEItemKey.of(lot);
var cell = drive.getCellInventory(0);
if (!left.put(level, List.of(lot), Optional.empty(), true).done()) {
    throw new AssertionError("Simulated deposit failed");
}
if (cell.getAvailableStacks().get(key) != 0) throw new AssertionError("Simulation leaked stock");
var deposit = left.put(level, List.of(lot), Optional.empty(), false);
if (!deposit.done() || cell.getAvailableStacks().get(key) != 12) throw new AssertionError(deposit);
var wrong = lot.copyWithCount(5);
wrong.getOrCreateTag().putInt("lot", 78);
if (right.take(level, List.of(new Pull.Exact(wrong)), Optional.empty(), false).done()) {
    throw new AssertionError("Wrong NBT accepted");
}
var pick = new Pull.Exact(lot.copyWithCount(5));
if (!right.take(level, List.of(pick), Optional.empty(), true).done()
        || cell.getAvailableStacks().get(key) != 12) {
    throw new AssertionError("Simulated withdrawal changed stock");
}
if (!right.take(level, List.of(pick), Optional.empty(), false).done()) {
    throw new AssertionError("Withdrawal failed");
}
var reader = left.reader(level, Optional.empty());
if (!reader.step(64)) throw new AssertionError("Incomplete grid read");
var stock = reader.result().entries();
if (stock.size() != 1 || stock.get(0).count() != 7
        || !ItemStack.isSameItemSameTags(stock.get(0).prototype(), lot)) {
    throw new AssertionError("Wrong grid remainder " + stock);
}
// Remove the physical cell and decode its contents independently of the grid.
var removed = drive.getInternalInventory().extractItem(0, 1, false);
return StorageCells.getCellInventory(removed, null).getAvailableStacks().get(key);
`,
  }),
});

const driver = new BlockwrightDriver();
let game;
try {
  game = await driver.launch("server", {
    config: "blockwright-forge.toml#storage_ae2",
    loader: "forge",
    instance: "storage-ae2-" + randomUUID(),
    agentMod: process.env.FORGE_AGENT,
  });
  await game.waitForReady({ timeoutMs: 180_000 });
  const server = minecraft.server(game);
  // The two ME Chests are access points. Only the drive contains a cell.
  await world.command(server, [
    "forceload add 0 0",
    "setblock 2 -60 2 ae2:drive",
    "setblock 1 -60 2 ae2:chest",
    "setblock 3 -60 2 ae2:chest",
    "setblock 2 -60 3 ae2:creative_energy_cell",
  ]);
  assert.equal(await server.run(mount), true);
  await tick.step(server, 100);
  assert.equal(await server.run(exchange), 7);
  console.log("Forge AE2 powered grid, tagged stock and removable cell checks passed");
} finally {
  await game?.close();
  await driver.closeAsync();
}

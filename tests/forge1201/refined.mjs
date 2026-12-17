import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { BlockwrightDriver, defineTask, javaTask, minecraft, tick, world } from "./blockwright.mjs";

const exchange = defineTask({
  name: "folkways.forge.refined",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.facility.api.control.Pull",
      "io.github.izakyl.folkways.core.inventory.api.port.StoreAccess",
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
    ],
    body: `
var level = ctx.server().overworld();
var left = StoreAccess.at(level, new BlockPos(1, -60, 2)).orElseThrow();
var right = StoreAccess.at(level, new BlockPos(3, -60, 2)).orElseThrow();
if (left.unavailable(level).isPresent()) throw new AssertionError(left.unavailable(level));
if (!left.identity().key().equals(right.identity().key())) throw new AssertionError("Separate pools");
var lot = new ItemStack(Items.APPLE, 12);
lot.getOrCreateTag().putInt("lot", 77);
if (!left.put(level, List.of(lot), Optional.empty(), true).done()) {
    throw new AssertionError("Simulated deposit failed");
}
var empty = right.reader(level, Optional.empty());
if (!empty.step(64) || !empty.result().entries().isEmpty()) throw new AssertionError("Simulation leaked items");
if (!left.put(level, List.of(lot), Optional.empty(), false).done()) throw new AssertionError("Deposit failed");
var wrong = lot.copy();
wrong.getOrCreateTag().putInt("lot", 78);
if (right.take(level, List.of(new Pull.Exact(wrong)), Optional.empty(), false).done()) {
    throw new AssertionError("Wrong NBT accepted");
}
if (!right.take(level, List.of(new Pull.Exact(lot.copyWithCount(5))), Optional.empty(), false).done()) {
    throw new AssertionError("Withdrawal failed");
}
var reader = left.reader(level, Optional.empty());
if (!reader.step(64)) throw new AssertionError("Incomplete read");
var contents = reader.result().entries();
if (contents.size() != 1 || !ItemStack.isSameItemSameTags(contents.get(0).prototype(), lot)) {
    throw new AssertionError("Wrong remainder");
}
return contents.get(0).count();
`,
  }),
});

const driver = new BlockwrightDriver();
let game;
try {
  game = await driver.launch("server", {
    config: "blockwright-forge.toml#storage_rs",
    loader: "forge",
    instance: "storage-rs-" + randomUUID(),
    agentMod: process.env.FORGE_AGENT,
  });
  await game.waitForReady({ timeoutMs: 180_000 });
  const server = minecraft.server(game);
  await world.command(server, [
    "forceload add 0 0",
    "setblock 2 -60 1 refinedstorage:1k_storage_block",
    "setblock 1 -60 2 refinedstorage:grid",
    "setblock 3 -60 2 refinedstorage:crafting_grid",
    "setblock 2 -60 2 refinedstorage:creative_controller",
  ]);
  await tick.step(server, 60);
  assert.equal(await server.run(exchange), 7);
  console.log("Forge Refined Storage shared stock and NBT checks passed");
} finally {
  await game?.close();
  await driver.closeAsync();
}

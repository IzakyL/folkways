import { expect, test } from "@playwright/test";
import { defineTask, javaTask, tick, world } from "@izakyl/blockwright-minecraft";
import { sameStack, tagLot } from "../../platforms/storage";
import { withServer } from "../../shared/harness/server";

const exchange = defineTask<void, number>({
  name: "folkways.storage.refined",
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
${tagLot("lot", 77)};
if (!left.put(level, List.of(lot), Optional.empty(), true).done()) {
    throw new AssertionError("Simulated deposit failed");
}
var empty = right.reader(level, Optional.empty());
if (!empty.step(64) || !empty.result().entries().isEmpty()) throw new AssertionError("Simulation leaked items");
if (!left.put(level, List.of(lot), Optional.empty(), false).done()) throw new AssertionError("Deposit failed");
var wrong = lot.copy();
${tagLot("wrong", 78)};
if (right.take(level, List.of(new Pull.Exact(wrong)), Optional.empty(), false).done()) {
    throw new AssertionError("Wrong lot accepted");
}
if (!right.take(level, List.of(new Pull.Exact(lot.copyWithCount(5))), Optional.empty(), false).done()) {
    throw new AssertionError("Withdrawal failed");
}
var reader = left.reader(level, Optional.empty());
if (!reader.step(64)) throw new AssertionError("Incomplete read");
var contents = reader.result().entries();
if (contents.size() != 1 || !${sameStack}(contents.get(0).prototype(), lot)) {
    throw new AssertionError("Wrong remainder");
}
return contents.get(0).count();
`,
  }),
});

test("Refined Storage grids share stock and preserve lot identity during transfers", async () => {
  await withServer("refined", { forge: "storage_rs", neoforge: "rs2" }, async server => {
    await world.command(server, [
      "forceload add 0 0",
      "setblock 2 -60 1 refinedstorage:1k_storage_block",
      "setblock 1 -60 2 refinedstorage:grid",
      "setblock 3 -60 2 refinedstorage:crafting_grid",
      "setblock 2 -60 2 refinedstorage:creative_controller",
    ]);
    await tick.step(server, 60);
    expect(await server.run(exchange)).toBe(7);
  });
});

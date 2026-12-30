import { expect, test } from "@playwright/test";
import { defineTask, javaTask, tick, world } from "@izakyl/blockwright-minecraft";
import { withServer } from "../../shared/harness/server";

const deck = defineTask<void, number>({
  name: "folkways.server.sableDeck",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.world.api.Realm",
      "io.github.izakyl.folkways.core.world.api.WorldSpaces",
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.level.block.Blocks",
    ],
    body: `
var level = ctx.server().overworld();
var frames = WorldSpaces.frames(level);
if (frames.size() != 1) throw new AssertionError("Expected one assembled deck, got " + frames.size());
var frame = frames.getFirst();
var bounds = frame.bounds().orElseThrow();
int planks = 0;
for (var local : BlockPos.betweenClosed(bounds.minX(), bounds.minY(), bounds.minZ(),
        bounds.maxX(), bounds.maxY(), bounds.maxZ())) {
    var storage = frame.storage(local);
    if (!level.getBlockState(storage).is(Blocks.OAK_PLANKS)) continue;
    var address = WorldSpaces.at(level, storage);
    if (!address.realm().equals(new Realm.Frame(frame.id())) || !address.cell().equals(local)) {
        throw new AssertionError("Deck block has wrong frame address: " + address);
    }
    if (!WorldSpaces.storage(level, address).orElseThrow().equals(storage)) {
        throw new AssertionError("Deck block does not resolve to its plot: " + address);
    }
    planks++;
}
return planks;`,
  }),
});

test("Sable assembly gives every deck block a reversible Folkways frame address", async () => {
  await withServer("sable-deck", { forge: "sable", neoforge: "sable" }, async server => {
    await world.command(server, "forceload add 0 0");
    await tick.sprint(server, 20);
    await world.command(server, "fill 2 -55 2 4 -55 4 minecraft:oak_planks");
    await world.command(server, "sable assemble area 2 -55 2 4 -55 4");
    expect(await server.run(deck)).toBe(9);
  });
});

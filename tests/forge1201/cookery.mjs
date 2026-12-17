import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { BlockwrightDriver, defineTask, javaTask, minecraft, tick, world } from "./blockwright.mjs";

const kitchen = defineTask({
  name: "folkways.forge.cookery",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.facility.api.Ports",
      "io.github.izakyl.folkways.core.shell.cookery.api.Appliances",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "io.github.izakyl.folkways.vanilla.cookery.tavern.TavernCounterBlockEntity",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.registries.BuiltInRegistries",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
    ],
    body: `
var level = ctx.server().overworld();
for (int x = 0; x < 2; x++) {
    var at = WorldPos.of(level, new BlockPos(x, -60, 0));
    if (Ports.part(level, at, Appliances.INPUT).isEmpty()) {
        throw new AssertionError("No appliance input at " + at);
    }
}
var pos = new BlockPos(2, -60, 0);
if (!(level.getBlockEntity(pos) instanceof TavernCounterBlockEntity counter)) {
    throw new AssertionError("Bar counter mixin did not apply");
}
if (counter.canPlaceItem(0, new ItemStack(Items.BREAD))) {
    throw new AssertionError("Counter accepted food");
}
var wine = new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation("kaleidoscope_tavern", "wine")));
wine.getOrCreateTag().putInt("lot", 23);
counter.setItem(0, wine);
var restored = new TavernCounterBlockEntity(pos, level.getBlockState(pos));
restored.load(counter.saveWithoutMetadata());
if (!ItemStack.isSameItemSameTags(wine, restored.getItem(0))) {
    throw new AssertionError("Bottle data changed on reload");
}
return restored.getItem(0).getCount();
`,
  }),
});

const driver = new BlockwrightDriver();
let game;
try {
  game = await driver.launch("server", {
    config: "blockwright-forge.toml#cookery-tavern",
    loader: "forge",
    instance: "cookery-" + randomUUID(),
    agentMod: process.env.FORGE_AGENT,
  });
  await game.waitForReady({ timeoutMs: 180_000 });
  const server = minecraft.server(game);
  await world.command(server, [
    "forceload add 0 0",
    "setblock 0 -60 0 kaleidoscope_cookery:pot",
    "setblock 1 -60 0 kaleidoscope_cookery:chopping_board",
    "setblock 2 -60 0 kaleidoscope_tavern:bar_counter",
  ]);
  await tick.sprint(server, 100);
  assert.equal(await server.run(kitchen), 1);
  console.log("Forge Cookery appliance ports and Tavern counter persistence passed");
} finally {
  await game?.close();
  await driver.closeAsync();
}

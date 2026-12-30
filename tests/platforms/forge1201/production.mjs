import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { targets } from "../../shared/harness/platform.ts";
import { BlockwrightDriver } from "@izakyl/blockwright-client";
import { defineTask, javaTask, minecraft, tick, world } from "@izakyl/blockwright-minecraft";

const order = defineTask({
  name: "folkways.forge.production.order",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.api.Claimed",
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.item.api.ItemSpec",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "io.github.izakyl.folkways.vanilla.orders.Orders",
      "io.github.izakyl.folkways.core.store.api.ColonyStores",
      "io.github.izakyl.folkways.vanilla.wares.WaresContent",
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.item.Items",
    ],
    body: `
var level = ctx.server().overworld();
var home = Colonies.all(ctx.server()).get(0);
var input = WorldPos.of(level, new BlockPos(2, -60, 2));
var output = WorldPos.of(level, new BlockPos(7, -60, 2));
var table = WorldPos.of(level, new BlockPos(2, -60, 3));
home.hold(ColonyStores.ID, new Claimed.Block(input)).orElseThrow();
home.hold(ColonyStores.ID, new Claimed.Block(output)).orElseThrow();
home.hold(WaresContent.STATION, new Claimed.Block(table)).orElseThrow();
return !Orders.keep(home, level, output, ItemSpec.of(Items.STICK), 4).refused();
`,
  }),
});

export async function runScenario() {
  const driver = new BlockwrightDriver();
  let game;
  try {
    game = await driver.launch("server", {
      config: targets.forge1201.config,
      loader: "forge",
      instance: "production-" + randomUUID(),
      agentMod: process.env.FORGE_AGENT,
    });
    console.log("Starting", game.instanceDir);
    await game.waitForReady({ timeoutMs: 180_000 });
    const server = minecraft.server(game);
    const command = (...commands) => world.command(server, commands);
    const advance = async ticks => {
      const result = await tick.sprint(server, ticks);
      assert.equal(result.gameTime - result.startGameTime, ticks);
      assert.equal(result.frozen, true);
    };

    await command(
      "forceload add 0 0",
      "gamerule randomTickSpeed 0",
      "fill 0 -61 0 10 -61 6 stone",
      "setblock 2 -60 2 barrel",
      "setblock 7 -60 2 barrel",
      "setblock 2 -60 3 crafting_table",
      "setblock 3 -60 3 furnace",
      "setblock 4 -60 3 stonecutter",
      'execute if data block 2 -60 3 {id:"folkways_vanilla:work_site"}',
      'execute if data block 4 -60 3 {id:"folkways_vanilla:work_site"}',
      "folkways found 2 -60 1",
      "folkways register 2 -60 2",
      "folkways register 7 -60 2",
      "folkways workshop 2 -60 3",
      "folkways workshop 3 -60 3",
      "folkways workshop 4 -60 3",
      "item replace block 2 -60 2 container.0 with oak_planks 1",
      "folkways stock 7 -60 2 stick 4",
      "execute positioned 2.5 -60 1.5 run folkways recruit",
    );
    await advance(40);
    await command(
      'execute if data block 2 -60 2 Items[{id:"minecraft:oak_planks",Count:1b}]',
      "item replace block 2 -60 2 container.1 with spruce_planks 1",
    );
    await advance(180);
    await command(
      'execute if data block 7 -60 2 Items[{id:"minecraft:stick",Count:4b}]',
      "execute unless data block 2 -60 2 Items[0]",
      "item replace block 2 -60 2 container.0 with raw_iron 2",
      "item replace block 2 -60 2 container.1 with coal 1",
      "folkways stock 7 -60 2 iron_ingot 1",
    );
    await advance(100);
    await command("execute if block 3 -60 3 furnace[lit=true]", "execute if data block 3 -60 3 FolkwaysFurnaceBatches[0]");
    await advance(300);
    await command(
      'execute if data block 7 -60 2 Items[{id:"minecraft:iron_ingot",Count:1b}]',
      'execute if data block 2 -60 2 Items[{id:"minecraft:raw_iron",Count:1b}]',
      'execute unless data block 2 -60 2 Items[{id:"minecraft:coal"}]',
      "item replace block 2 -60 2 container.1 with stone 1",
      "folkways stock 7 -60 2 stone_stairs 1",
    );
    await advance(180);
    await command(
      'execute if data block 7 -60 2 Items[{id:"minecraft:stone_stairs",Count:1b}]',
      "setblock 2 -61 1 dirt",
      "item replace block 2 -60 2 container.1 with wooden_hoe",
      "item replace block 2 -60 2 container.2 with carrot",
      "folkways workshop 2 -61 1",
    );
    await advance(120);
    await command(
      "execute if block 2 -61 1 farmland",
      "execute if block 2 -60 1 carrots[age=0]",
      "setblock 2 -60 1 carrots[age=7]",
      "folkways stock 7 -60 2 carrot 1",
    );
    await advance(200);
    await command(
      'execute if data block 7 -60 2 Items[{id:"minecraft:carrot",Count:1b}]',
      "execute if block 2 -60 1 carrots[age=0]",
      "folkways unworkshop 2 -61 1",
      "setblock 2 -60 1 carrots[age=7]",
    );
    await advance(100);
    await command(
      "execute if block 2 -60 1 carrots[age=7]",
      "item replace block 2 -60 2 container.3 with milk_bucket",
      "item replace block 2 -60 2 container.4 with milk_bucket",
      "item replace block 2 -60 2 container.5 with milk_bucket",
      "item replace block 2 -60 2 container.6 with sugar 2",
      "item replace block 2 -60 2 container.7 with egg",
      "item replace block 2 -60 2 container.8 with wheat 3",
      "folkways stock 7 -60 2 cake 1",
    );
    await advance(220);
    await command(
      'execute if data block 7 -60 2 Items[{id:"minecraft:cake",Count:1b}]',
      'execute if data block 2 -60 2 Items[{id:"minecraft:bucket",Count:3b}]',
      "setblock 2 -60 4 smithing_table",
      "folkways workshop 2 -60 4",
      "item replace block 2 -60 2 container.4 with netherite_upgrade_smithing_template",
      "item replace block 2 -60 2 container.5 with diamond_sword",
      "item replace block 2 -60 2 container.6 with netherite_ingot",
      "folkways stock 7 -60 2 netherite_sword 1",
    );
    await advance(220);
    await command(
      'execute if data block 7 -60 2 Items[{id:"minecraft:netherite_sword",Count:1b}]',
      'execute unless data block 2 -60 2 Items[{id:"minecraft:netherite_ingot"}]',
    );
    await command(
      'setblock 2 -60 5 folkways_vanilla:creative_supply_box{all:0b,whitelist:["iminecraft:gold_ingot"]}',
      "folkways workshop 2 -60 5",
      "folkways stock 7 -60 2 diamond 2",
    );
    await advance(150);
    await command(
      'execute unless data block 7 -60 2 Items[{id:"minecraft:diamond"}]',
      "folkways stock 7 -60 2 gold_ingot 3",
    );
    await advance(180);
    await command(
      'execute if data block 7 -60 2 Items[{id:"minecraft:gold_ingot",Count:3b}]',
      'execute if data block 2 -60 5 {generated:{"minecraft:gold_ingot":3L}}',
    );

    // Start with new stores under the shared planner. No Forge stock targets or workshops remain.
    await command(
      "folkways unregister 2 -60 2",
      "folkways unregister 7 -60 2",
      "folkways unworkshop 2 -60 3",
      "folkways unworkshop 3 -60 3",
      "folkways unworkshop 4 -60 3",
      "folkways unworkshop 2 -60 4",
      "folkways unworkshop 2 -60 5",
      "setblock 2 -60 2 chest",
      "setblock 7 -60 2 chest",
      "item replace block 2 -60 2 container.0 with oak_planks 2",
    );
    assert.equal(await server.run(order), true);
    const filled = 'execute if data block 7 -60 2 Items[{id:"minecraft:stick",Count:4b}]';
    for (let attempt = 0; attempt < 10; attempt++) {
      await tick.step(server, 40);
      if ((await world.command(server, filled, { allowFailure: true })).success) break;
    }
    await command(filled, "execute unless data block 2 -60 2 Items[0]");
    assert.equal((await world.stop(server)).exited, true);
    console.log("Forge production passed");
  } finally {
    await game?.close();
    await driver.closeAsync();
  }
}

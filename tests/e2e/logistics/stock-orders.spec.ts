import { rules } from "../../platforms/game-rules";
import { expect, test } from "@playwright/test";
import { defineTask, javaTask, tick, world, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { foundColonyFast, foundingBox, waitForGroundedPlayer, type Vec } from "../../shared/colony/colony-founding";
import { commandPos } from "../../shared/harness/bw-helpers";
import { seededServer } from "../../shared/harness/mod-settings";
import { tracePath } from "../../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";

const KEEP_STICKS = defineTask<{ colony: string; input: Vec; output: Vec; table: Vec }, boolean>({
  name: "folkways.orders.keep-sticks",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.api.Claimed",
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.item.api.ItemSpec",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "io.github.izakyl.folkways.vanilla.orders.Orders",
      "io.github.izakyl.folkways.vanilla.wares.WaresContent",
      "io.github.izakyl.folkways.core.store.api.ColonyStores",
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.item.Items",
    ],
    members: `
private static BlockPos block(Object value) {
    var pos = (Map<?, ?>) value;
    return new BlockPos(((Number) pos.get("x")).intValue(), ((Number) pos.get("y")).intValue(),
        ((Number) pos.get("z")).intValue());
}
`,
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var home = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var input = WorldPos.of(level, block(args.value("input")));
var output = WorldPos.of(level, block(args.value("output")));
var table = WorldPos.of(level, block(args.value("table")));
home.hold(ColonyStores.ID, new Claimed.Block(input)).orElseThrow();
home.hold(ColonyStores.ID, new Claimed.Block(output)).orElseThrow();
home.hold(WaresContent.STATION, new Claimed.Block(table)).orElseThrow();
return !Orders.keep(home, level, output, ItemSpec.of(Items.STICK), 4).refused();
`,
  }),
});

test("a standing order crafts four sticks, then replaces only the withdrawn stock by hauling", async ({}, testInfo) => {
  const run = "stock-orders-" + newRunId();
  let pair: E2EPair | undefined;
  const containers: Vec[] = [];
  try {
    pair = await launchPair({
      server: { trace: tracePath("e2e", run + "-server"), instance: seededServer(run + "-server") },
      client: { trace: tracePath("e2e", run + "-client"), instance: run + "-client" },
      snapshot: { containers, entityTypes: ["folkways_vanilla:resident"] },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    const { min, max } = foundingBox(origin);
    await world.command(server, [
      "difficulty peaceful",
      rules.fixedTime,
      `fill ${min.x} ${origin.y - 1} ${min.z} ${max.x} ${origin.y - 1} ${max.z} smooth_stone`,
    ]);
    const { evidence } = await foundColonyFast(server, client, player.name, { origin, residentCount: 1 });
    const input = { ...origin, z: origin.z + 3 };
    const output = { ...input, x: input.x + 5 };
    const table = { ...input, z: input.z + 1 };
    containers.push(input, output);
    await world.command(server, [
      `setblock ${commandPos(input)} chest`,
      `setblock ${commandPos(output)} chest`,
      `setblock ${commandPos(table)} crafting_table`,
      `item replace block ${commandPos(input)} container.0 with oak_planks 2`,
    ]);
    expect(await server.run(KEEP_STICKS, { colony: evidence.colonyId, input, output, table })).toBe(true);
    await waitForStock(server, output);
    expect(await stock(server, input)).toEqual([]);

    // Withdraw the crafted batch and supply six sticks without issuing a second order.
    await world.command(server, [
      `data remove block ${commandPos(output)} Items`,
      `item replace block ${commandPos(input)} container.0 with stick 6`,
    ]);
    expect(await stock(server, output)).toEqual([]);
    await waitForStock(server, output);
    expect(await stock(server, input)).toEqual([{ id: "minecraft:stick", count: 2 }]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

async function stock(server: MinecraftServer, at: Vec) {
  const chest = await world.container(server, at, { dimension: "minecraft:overworld" });
  expect(chest.isContainer, commandPos(at)).toBe(true);
  return chest.slots!.map(({ id, count }) => ({ id, count }));
}

async function waitForStock(server: MinecraftServer, at: Vec) {
  for (let attempt = 0; attempt < 30; attempt++) {
    await tick.step(server, 40);
    if ((await stock(server, at)).some(slot => slot.id === "minecraft:stick" && slot.count >= 4)) break;
  }
  expect(await stock(server, at)).toEqual([{ id: "minecraft:stick", count: 4 }]);
}

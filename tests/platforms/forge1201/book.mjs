import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { targets } from "../../shared/harness/platform.ts";
import { launchPair } from "@izakyl/blockwright-client";
import { defineTask, javaTask, minecraft, player, tick, world } from "@izakyl/blockwright-minecraft";
import { checkCombat } from "./combat.mjs";

const inspect = defineTask({
  name: "folkways.forge.stock",
  side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.colony.api.Settlements", "net.minecraft.core.BlockPos"],
    body: `
var pos = new BlockPos(1, -60, 1);
var colony = Settlements.get(ctx.server().overworld()).nearest(pos).orElseThrow();
if (!colony.chests().contains(pos)) return -1;
return colony.target(pos).getCount();
`,
  }),
});

const charter = defineTask({
  name: "folkways.forge.charter",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.charter.Charters",
      "io.github.izakyl.folkways.core.colony.charter.CurrentColony",
    ],
    body: `
var founder = ctx.server().getPlayerList().getPlayers().get(0);
var colony = CurrentColony.of(founder).orElseThrow();
var charter = Charters.of(ctx.server(), colony);
if (!charter.founder(founder.getUUID()) || !charter.name().equals("Oak Village")) return "";
return colony.id().toString();
`,
  }),
});

const selected = defineTask({
  name: "folkways.forge.selected",
  side: "client",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.charter.CurrentColony",
      "net.minecraft.client.Minecraft",
    ],
    body: `
return CurrentColony.id(((Minecraft) ctx.client()).player).orElseThrow().toString();
`,
  }),
});

export async function runScenario() {
  const agentMod = process.env.FORGE_AGENT;
  const id = randomUUID();
  const pair = await launchPair({
    config: targets.forge1201.config,
    loader: "forge",
    server: { agentMod, instance: `book-server-${id}` },
    client: { agentMod, instance: `book-client-${id}` },
  });
  try {
    const mc = minecraft(pair);
    const { server, client } = mc;
    await world.command(server, [
      "tp @p 1.5 -60 3.5",
      "setblock 1 -60 1 minecraft:barrel",
      "item replace entity @p weapon.mainhand with folkways_core:colony_book",
    ]);
    await tick.sprint(server, 10);
    await client.settle({ barrier: true });
    assert.equal((await player.useItem(client)).consumed, true);
    assert.equal(await server.run(inspect), -1);
    await world.command(server, "execute as @p run folkways charter rename Oak Village");
    const idOnServer = await server.run(charter);
    assert.notEqual(idOnServer, "");
    await client.settle({ barrier: true });
    assert.equal(await client.run(selected), idOnServer);
    const barrel = { x: 1, y: -60, z: 1 };
    await player.clickBlock(mc, barrel, { face: "south", button: "left" });
    await client.settle({ barrier: true });
    assert.equal(await server.run(inspect), 0);
    await world.command(server, "item replace entity @p weapon.offhand with minecraft:bread 5");
    await client.settle({ barrier: true });
    await player.useBlock(client, barrel, { face: "south" });
    assert.equal(await server.run(inspect), 5);
    await world.command(server, [
      "item replace entity @p weapon.offhand with minecraft:air",
      "item replace entity @p weapon.mainhand with minecraft:red_bed",
      "fill 2 -61 0 9 -61 5 minecraft:stone",
    ]);
    await client.settle({ barrier: true });
    await tick.step(server, 3);
    assert.equal((await player.useBlock(client, { x: 3, y: -61, z: 2 })).consumed, true);
    await world.command(server, [
      "execute if block 3 -60 2 minecraft:red_bed",
      "item replace entity @p weapon.mainhand with folkways_core:colony_book",
    ]);
    await client.settle({ barrier: true });
    const bed = { x: 3, y: -60, z: 2 };
    await player.useBlock(client, bed);
    await tick.sprint(server, 10);
    await player.useBlock(client, bed);
    const recruits = await world.command(server, "execute if entity @e[type=folkways_vanilla:resident]");
    assert.equal(recruits.resultCode, 1);
    // Recruits spawn on the bed. The route planner needs a walkable cell for its starting anchor.
    await world.command(server, "tp @e[type=folkways_vanilla:resident] 4.5 -60 3.5");
    await checkCombat(mc);
    console.log("Colony Book founding, charter synchronization, registration, stocking and bed recruitment passed");
  } finally {
    await pair.close();
  }
}

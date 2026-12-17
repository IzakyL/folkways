import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { BlockwrightDriver, defineTask, javaTask, minecraft, tick, world } from "./blockwright.mjs";

const imports = [
  "io.github.izakyl.folkways.airline.Airports",
  "io.github.izakyl.folkways.airline.AirportTower",
  "io.github.izakyl.folkways.airline.Helipads",
  "net.minecraft.core.BlockPos",
];

const inspect = defineTask({
  name: "folkways.forge.airline.inspect",
  side: "server",
  source: javaTask({
    imports,
    body: `
var level = ctx.server().overworld();
var tower = new BlockPos(1, -59, 8);
if (!(level.getBlockEntity(tower) instanceof AirportTower)) throw new AssertionError("Missing tower");
if (Airports.at(level, tower).isEmpty()) throw new AssertionError("Tower not registered on load");
Airports.rename(level, tower, "North Field");
if (!Airports.byName(level, "North Field").orElseThrow().tower().equals(tower)) {
    throw new AssertionError("Tower could not be looked up by name");
}
return Helipads.atCenter(level, new BlockPos(8, -60, 8)).orElseThrow().size();
`,
  }),
});

const cleared = defineTask({
  name: "folkways.forge.airline.cleared",
  side: "server",
  source: javaTask({
    imports,
    body: `
var level = ctx.server().overworld();
return Helipads.atCenter(level, new BlockPos(8, -60, 8)).isEmpty()
    && Airports.at(level, new BlockPos(1, -59, 8)).isEmpty()
    && Airports.byName(level, "North Field").isEmpty();
`,
  }),
});

const driver = new BlockwrightDriver();
let game;
try {
  game = await driver.launch("server", {
    config: "blockwright-forge.toml#airline",
    loader: "forge",
    instance: "airline-" + randomUUID(),
    agentMod: process.env.FORGE_AGENT,
  });
  console.log("Starting", game.instanceDir);
  await game.waitForReady({ timeoutMs: 180_000 });
  const server = minecraft.server(game);
  await world.command(server, [
    "forceload add 0 0",
    "fill 5 -60 5 11 -60 11 white_concrete",
    "fill 6 -60 6 10 -60 10 gray_concrete",
    "fill 7 -60 6 7 -60 10 white_concrete",
    "fill 9 -60 6 9 -60 10 white_concrete",
    "setblock 8 -60 8 white_concrete",
    "setblock 1 -60 8 stone",
    "setblock 1 -59 8 folkways_airline:airport_tower[facing=east]",
  ]);
  await tick.sprint(server, 20);
  assert.equal(await server.run(inspect), 7);
  await world.command(server, [
    "setblock 8 -60 8 gray_concrete",
    "setblock 1 -59 8 air",
  ]);
  await tick.sprint(server, 5);
  assert.equal(await server.run(cleared), true);
  console.log("Forge Airline tower registration, naming, helipad detection and removal passed");
} finally {
  await game?.close();
  await driver.closeAsync();
}

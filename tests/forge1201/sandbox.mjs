import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { defineTask, javaTask, launchPair, minecraft, tick, world } from "./blockwright.mjs";

const imports = [
  "io.github.izakyl.folkways.assistant.sandbox.Probe",
  "io.github.izakyl.folkways.assistant.sandbox.Sandbox",
  "io.github.izakyl.folkways.core.facility.api.mechanism.MechanismScan",
  "io.github.izakyl.folkways.core.world.api.WorldPos",
  "net.minecraft.core.BlockPos",
  "net.minecraft.world.level.block.Blocks",
];

const start = defineTask({
  name: "folkways.forge.sandbox.start",
  side: "server",
  source: javaTask({
    imports,
    body: `
var player = ctx.server().getPlayerList().getPlayers().get(0);
var level = ctx.server().overworld();
var pos = new BlockPos(8, -60, 8);
var scan = MechanismScan.box(level, pos, pos.east());
var power = new Probe.Input.Redstone(WorldPos.of(level, pos), true);
var request = new Probe.Request(scan, power, 80);
Sandbox.probe(player, request).thenAccept(reply ->
    player.getPersistentData().putString("test_probe", reply.toString()));
return Sandbox.probe(player, request).getNow(null).get("error").getAsString();
`,
  }),
});

const inspect = defineTask({
  name: "folkways.forge.sandbox.inspect",
  side: "server",
  source: javaTask({
    imports,
    body: `
var player = ctx.server().getPlayerList().getPlayers().get(0);
var level = ctx.server().overworld();
var copy = Sandbox.level(ctx.server()).orElseThrow();
var pos = new BlockPos(8, -60, 8);
return java.util.Map.of(
    "untouched", level.getBlockState(pos).isAir() && !level.hasNeighborSignal(pos.east()),
    "powered", copy.getBlockState(pos).is(Blocks.REDSTONE_BLOCK) && copy.hasNeighborSignal(pos.east()),
    "clean", copy.getBlockState(pos).isAir() && copy.getBlockState(pos.east()).isAir(),
    "busy", Sandbox.busy(),
    "report", player.getPersistentData().getString("test_probe"));
`,
  }),
});

const agentMod = process.env.FORGE_AGENT;
const id = randomUUID();
const pair = await launchPair({
  config: "blockwright-forge.toml",
  loader: "forge",
  server: { agentMod, instance: `sandbox-server-${id}` },
  client: { agentMod, instance: `sandbox-client-${id}` },
});
try {
  const { server } = minecraft(pair);
  await world.command(server, [
    "tp @p 4.5 -60 8.5",
    "setblock 9 -60 8 minecraft:redstone_lamp",
  ]);
  await tick.sprint(server, 10);
  assert.equal(await server.run(start), "sandbox_busy");
  let state;
  for (let i = 0; i < 20; i++) {
    await tick.sprint(server, 10);
    state = await server.run(inspect);
    if (state.powered || !state.busy) break;
  }
  assert.ok(state.powered && state.untouched && state.busy, JSON.stringify(state));
  await world.command(server, "save-all");
  await tick.sprint(server, 90);
  state = await server.run(inspect);
  assert.ok(state.clean && state.untouched && !state.busy, JSON.stringify(state));
  assert.equal(JSON.parse(state.report).input.result, "powered");
  console.log("Assistant sandbox isolation, concurrent probe refusal and cleanup passed");
} finally {
  await pair.close();
}

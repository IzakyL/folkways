import { java } from "../../platforms/java";
import { expect, test } from "@playwright/test";
import { defineTask, javaTask, tick, world } from "@izakyl/blockwright-minecraft";
import { launchPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";

type SandboxState = { untouched: boolean; powered: boolean; clean: boolean; busy: boolean; report: string };

const imports = [
  "io.github.izakyl.folkways.assistant.sandbox.Probe",
  "io.github.izakyl.folkways.assistant.sandbox.Sandbox",
  "io.github.izakyl.folkways.core.facility.api.mechanism.MechanismScan",
  "io.github.izakyl.folkways.core.world.api.WorldPos",
  "net.minecraft.core.BlockPos",
  "net.minecraft.world.level.block.Blocks",
];

const start = defineTask<void, string>({
  name: "folkways.sandbox.start",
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
    io.github.izakyl.folkways.core.world.api.PersistentTags.get(player).putString("test_probe", reply.toString()));
return Sandbox.probe(player, request).getNow(null).get("error").getAsString();
`,
  }),
});

const inspect = defineTask<void, SandboxState>({
  name: "folkways.sandbox.inspect",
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
    "report", io.github.izakyl.folkways.core.world.api.PersistentTags.get(player).${java.tagString("test_probe")});
`,
  }),
});

test("Assistant sandbox isolates redstone, rejects concurrent probes and cleans up after a save", async ({}, testInfo) => {
  const run = newRunId();
  const pair = await launchPair({
    config: "blockwright.toml#conversations",
    server: { instance: `sandbox-server-${run}` },
    client: { instance: `sandbox-client-${run}` },
  });
  try {
    const { server } = pair;
    await world.command(server, [
      "tp @p 4.5 -60 8.5",
      "setblock 9 -60 8 minecraft:redstone_lamp",
    ]);
    await tick.sprint(server, 10);
    expect(await server.run(start)).toBe("sandbox_busy");
    let state: SandboxState;
    for (let attempt = 0; attempt < 20; attempt++) {
      await tick.sprint(server, 10);
      state = await server.run(inspect);
      if (state.powered || !state.busy) break;
    }
    expect(state).toMatchObject({ powered: true, untouched: true, busy: true });
    await world.command(server, "save-all");
    await tick.sprint(server, 90);
    state = await server.run(inspect);
    expect(state).toMatchObject({ clean: true, untouched: true, busy: false });
    expect(JSON.parse(state.report).input.result).toBe("powered");
  } catch (error) {
    pair.failing(error);
    throw error;
  } finally {
    await pair.teardown(testInfo);
  }
});

import { expect, test } from "@playwright/test";
import { cameraPath, type Keyframe } from "@izakyl/blockwright-cinema";
import { camera, defineTask, javaTask, screen, tick, world } from "@izakyl/blockwright-minecraft";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { safeAction, tryCommand } from "../shared/harness/bw-helpers";
import { shaderEvidence } from "../shared/capture/shaders";
import { cinematicWorld, hideHud, launchPromoPair, promoClip, sleepMs, take, type PromoPair } from "./promo-kit";

// East to west as seen from the camera. The crew bay has a raised boarding step.
const BAYS = [
  { x: 2, name: "01-crew", subject: "A seated resident rides the crew pod down into its gate" },
  { x: -2, name: "02-emplacement", subject: "The Liberate emblem on the second pod descends past the collar" },
];

const STAGE = defineTask<Record<string, never>, { ready: boolean }>({
  name: "folkways.promo.drop-bay",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.vanilla.droppod.*",
      "io.github.izakyl.folkways.vanilla.person.PersonBody",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "net.minecraft.world.item.BlockItem",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.level.block.Blocks",
      "net.minecraft.world.level.block.state.properties.BlockStateProperties",
      "com.simibubi.create.AllBlocks",
      "com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock",
    ],
    body: `
var level = ctx.server().overworld();
for (int x = -10; x <= 10; x++) {
    for (int z = -9; z <= 4; z++) {
        var floor = new BlockPos(x, 199, z);
        var plank = (Math.abs(x) % 4 == 0 || z == -2)
            ? Blocks.DARK_OAK_PLANKS : Blocks.SPRUCE_PLANKS;
        level.setBlockAndUpdate(floor, plank.defaultBlockState());
    }
    var sill = new BlockPos(x, 200, 3);
    level.setBlockAndUpdate(sill, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
    level.setBlockAndUpdate(sill.above(), Blocks.WAXED_CUT_COPPER.defaultBlockState());
    level.setBlockAndUpdate(sill.above(2), Blocks.IRON_BARS.defaultBlockState());
    level.setBlockAndUpdate(sill.above(5), Blocks.DARK_OAK_LOG.defaultBlockState()
        .setValue(BlockStateProperties.AXIS, Direction.Axis.X));
    if (x % 4 == 0) {
        for (int y = 0; y <= 6; y++) {
            level.setBlockAndUpdate(sill.above(y), Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState());
        }
        level.setBlockAndUpdate(sill.north().above(4), Blocks.WAXED_CUT_COPPER.defaultBlockState());
        level.setBlockAndUpdate(sill.north().above(3), Blocks.LANTERN.defaultBlockState()
            .setValue(BlockStateProperties.HANGING, true));
        level.setBlockAndUpdate(sill.north().above(2), Blocks.BARREL.defaultBlockState());
    }
}
for (int x : new int[] {2, -2}) {
    var gate = new BlockPos(x, 200, 0);
    var tube = DropPodContent.LAUNCHER.get().defaultBlockState();
    level.setBlockAndUpdate(gate.below(), Blocks.AIR.defaultBlockState());
    level.setBlockAndUpdate(gate, tube);
    tube.getBlock().setPlacedBy(level, gate, tube, null, ItemStack.EMPTY);
    var stack = x > 0 ? DropPodContent.stack(PodBlock.Kind.CREW, "")
        : DropPodContent.stack(PodBlock.Kind.EMPLACEMENT, "gatling_sentry");
    var block = ((BlockItem) stack.getItem()).getBlock();
    var source = gate.above(2);
    level.setBlockAndUpdate(source, block.defaultBlockState());
    block.setPlacedBy(level, source, block.defaultBlockState(), null, stack);
    var pod = DropPodEntity.at(level, source).orElseThrow();
    if (x > 0) {
        var rider = PersonBody.RESIDENT.get().create(level);
        rider.moveTo(pod.position(), 180, 0);
        rider.setYHeadRot(180);
        rider.setNoAi(true);
        level.addFreshEntity(rider);
        if (!rider.startRiding(pod, true)) throw new IllegalStateException("Boarding failed");
    }

    var piston = gate.above(4);
    level.setBlockAndUpdate(piston, AllBlocks.MECHANICAL_PISTON.getDefaultState()
        .setValue(BlockStateProperties.FACING, Direction.DOWN)
        .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true));
    for (int i = 1; i <= 2; i++) {
        level.setBlockAndUpdate(piston.above(i), AllBlocks.PISTON_EXTENSION_POLE.getDefaultState()
            .setValue(BlockStateProperties.FACING, Direction.DOWN));
    }
    for (int side : new int[] {-1, 1}) {
        var edge = gate.offset(side, 0, 0);
        level.setBlockAndUpdate(edge, AllBlocks.ANDESITE_CASING.getDefaultState());
        level.setBlockAndUpdate(edge.above(), AllBlocks.BRASS_CASING.getDefaultState());
        level.setBlockAndUpdate(edge.above(4).north(), AllBlocks.ANDESITE_CASING.getDefaultState());
        level.setBlockAndUpdate(edge.above(4).south(), AllBlocks.BRASS_CASING.getDefaultState());
        level.setBlockAndUpdate(edge.above(5), Blocks.DARK_OAK_LOG.defaultBlockState());
        level.setBlockAndUpdate(edge.above(2).south(), Blocks.CHAIN.defaultBlockState());
        level.setBlockAndUpdate(edge.above(3).south(), Blocks.CHAIN.defaultBlockState());
        level.setBlockAndUpdate(edge.north(), Blocks.POLISHED_DEEPSLATE_STAIRS.defaultBlockState()
            .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
    }
    if (x > 0) {
        // A full-height boarding step masks the rider's extended boots as the seat descends.
        var step = gate.north();
        level.setBlockAndUpdate(step, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
        level.setBlockAndUpdate(step.above(), AllBlocks.BRASS_CASING.getDefaultState());
        level.setBlockAndUpdate(step.above(2), Blocks.WAXED_COPPER_TRAPDOOR.defaultBlockState());
        for (int side : new int[] {-1, 1}) {
            var corner = step.offset(side, 0, 0);
            level.setBlockAndUpdate(corner, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            level.setBlockAndUpdate(corner.above(), Blocks.WAXED_CUT_COPPER_STAIRS.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, side < 0 ? Direction.EAST : Direction.WEST));
            level.setBlockAndUpdate(corner.above(3), Blocks.LANTERN.defaultBlockState()
                .setValue(BlockStateProperties.HANGING, true));
        }
    }
    level.setBlockAndUpdate(piston.east(), AllBlocks.COGWHEEL.getDefaultState()
        .setValue(BlockStateProperties.AXIS, Direction.Axis.X));
}
return Map.of("ready", true);`,
  }),
});

const DRIVE = defineTask<{ x: number; action: string }, { loaded: boolean; passenger: boolean; cargo: string }>({
  name: "folkways.promo.drop-bay-drive",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity",
      "com.simibubi.create.AllBlocks",
      "com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "net.minecraft.world.level.block.state.properties.BlockStateProperties",
    ],
    body: `
var level = ctx.server().overworld();
var args = Args.of(ctx);
var pos = new BlockPos(((Number) args.value("x")).intValue(), 200, 0);
if (args.string("action").equals("start")) {
    var motor = pos.above(4).west();
    level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState()
        .setValue(BlockStateProperties.FACING, Direction.EAST));
    ((CreativeMotorBlockEntity) level.getBlockEntity(motor)).generatedSpeed.setValue(16);
}
var gate = (LauncherBlockEntity) level.getBlockEntity(pos);
var pod = gate.loaded() ? gate.pod().orElse(null) : null;
return Map.of("loaded", gate.loaded(), "passenger", pod != null && pod.getFirstPassenger() != null,
    "cargo", pod != null ? pod.cargo() : "");`,
  }),
});

function trackingShot(bay: number) {
  const center = bay + .5;
  const side = Math.sign(bay);
  const key = (at: number, offset: number, y: number, z: number, target: number): Keyframe => ({
    at, position: { x: center + side * offset, y, z }, target: { x: center, y: target, z: .5 },
  });
  if (bay > 0) {
    return cameraPath([
      key(0, 1.05, 203.4, -2.4, 203.15),
      key(1.6, .4, 203.45, -2.9, 203.1),
      key(3.1, -.35, 203.5, -3.45, 202.8),
      key(5, -1.45, 204, -4.15, 202.9),
    ]);
  }
  return cameraPath([
    key(0, 1.25, 203.5, -2.6, 203),
    key(1.6, .45, 203.2, -3.25, 202.8),
    key(3.1, -.4, 202.5, -3.8, 201.7),
    key(5, -1.5, 202.4, -4, 201.4),
  ]);
}

test("two Create pistons seat a crew pod and an emplacement pod", async ({}, testInfo) => {
  const run = take("drop-bay");
  let pair: PromoPair | undefined;
  try {
    pair = await launchPromoPair("drop-bay", { config: "blockwright.toml#promo-sortie" });
    const { client, server } = pair;
    const player = (await waitForGroundedPlayer(server)).name;
    await tryCommand(server, `op ${player}`);
    await cinematicWorld(server);
    await world.command(server, "time set 10000");
    await world.command(server, `gamemode spectator ${player}`);
    await world.command(server, `tp ${player} 0 202 -6`);
    await server.run(STAGE, {});
    await tick.sprint(server, 50);
    await safeAction(() => screen.dismiss(client));
    await hideHud(client);
    for (const bay of BAYS) {
      const path = trackingShot(bay.x);
      const poses = Array.from({ length: path.end * 10 + 1 }, (_, i) => path.at(i / 10));
      const fov = 48;
      await camera.set(client, { ...poses[0], fov });
      await sleepMs(3000);
      await server.run(DRIVE, { x: bay.x, action: "probe" });
      const gates = await promoClip(run, client, server, bay.name, {
        subject: bay.subject, worldState: { bay: bay.x }, seconds: 5.5,
        during: async () => {
          await camera.fly(client, { poses, durationMs: path.end * 1000, fov });
          await sleepMs(1600);
          await server.run(DRIVE, { x: bay.x, action: "start" });
        },
      });
      const state = await server.run(DRIVE, { x: bay.x, action: "probe" });
      run.note(bay.name, { gates, state });
      expect(state.loaded).toBe(true);
      if (bay.x > 0) expect(state.passenger).toBe(true);
      else expect(state.cargo).toBe("gatling_sentry");
    }
    run.note("shaders", shaderEvidence(pair.clientInstance));
  } catch (error) {
    pair?.failing(error);
    run.note("failure", String(error));
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

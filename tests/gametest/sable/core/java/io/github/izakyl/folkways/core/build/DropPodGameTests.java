package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.vanilla.droppod.DropPodContent;
import io.github.izakyl.folkways.vanilla.droppod.DropPodEntity;
import io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity;
import io.github.izakyl.folkways.vanilla.droppod.PodBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import io.github.izakyl.folkways.vanilla.droppod.DropPodLauncher;
import io.github.izakyl.folkways.vanilla.droppod.PodBlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_core")
@PrefixGameTestTemplate(false)
public final class DropPodGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DropPodGameTests.class);
    }

    private static DropPodEntity place(GameTestHelper helper, BlockPos lower) {
        var level = helper.getLevel();
        var stack = DropPodContent.stack(PodBlock.Kind.CREW, "");
        var block = (PodBlock) ((BlockItem) stack.getItem()).getBlock();
        level.setBlockAndUpdate(lower, block.defaultBlockState());
        block.setPlacedBy(level, lower, block.defaultBlockState(), null, stack);
        var pod = DropPodEntity.at(level, lower).orElseThrow();
        Cleanup.on(helper, pod::discard);
        return pod;
    }

    private static BlockState create(String name) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", name)).defaultBlockState();
    }

    private static LauncherBlockEntity tube(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        var state = DropPodContent.LAUNCHER.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        level.setBlockAndUpdate(pos.above(), state.setValue(DropPodLauncher.HALF,
            net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        return (LauncherBlockEntity) level.getBlockEntity(pos);
    }

    private static DropPodEntity load(GameTestHelper helper, BlockPos pos) {
        var level = helper.getLevel();
        var pod = place(helper, pos.above(2));
        for (int i = 0; i < 2; i++) {
            BlockPos source = pos.above(2 + i);
            var data = (PodBlockEntity) level.getBlockEntity(source);
            var slot = (LauncherBlockEntity) level.getBlockEntity(pos.above(i));
            helper.assertTrue(slot.load(new StructureBlockInfo(source, level.getBlockState(source),
                data.saveWithoutMetadata(level.registryAccess()))), "slot accepts pod half");
            level.setBlockAndUpdate(source, Blocks.AIR.defaultBlockState());
        }
        return pod;
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 700)
    public static void emptyAndBlockedGatesStillFire(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 4, 2));
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        var gate = tube(level, pos);
        gate.fire();
        helper.assertTrue(!gate.loaded(), "empty gate remains unloaded");
        var pod = load(helper, pos);
        helper.assertTrue(gate.loaded() && gate.blocked(), "loaded even if obstructed");
        var estimate = gate.landing();
        gate.fire();
        helper.assertTrue(!gate.loaded(), "chamber cleared");
        helper.runAtTickTime(10, () -> {
            helper.assertTrue(pod.landed(), "blocked pod lands");
            helper.assertTrue(pod.position().distanceTo(estimate) < 1.5, "estimate and landing agree");
        });
        helper.runAtTickTime(620, () -> {
            helper.assertTrue(pod.isRemoved(), "empty landed pod disappears");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 60)
    public static void redstoneOnlyFiresOnRisingEdge(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 4, 2));
        var gate = tube(level, pos);
        var first = load(helper, pos);
        level.setBlockAndUpdate(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        helper.runAtTickTime(5, () -> {
            helper.assertTrue(!first.docked() && !gate.loaded(), "first pulse fired");
            load(helper, pos);
        });
        helper.runAtTickTime(12, () -> {
            helper.assertTrue(gate.loaded(), "a held signal did not fire again");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 100)
    public static void aPodOnAShipFiresThroughTheGate(GameTestHelper helper) {
        var deck = SableShipyardGameTests.deck(helper, new BlockPos(84, 100, 156), 3);
        var level = deck.level();
        BlockPos pos = deck.stored(deck.deck().below());
        var gate = tube(level, pos);
        var pod = load(helper, pos);
        var rider = EntityType.PIG.create(level);
        rider.setPos(pod.position());
        level.addFreshEntity(rider);
        Cleanup.on(helper, rider::discard);
        helper.assertTrue(rider.startRiding(pod), "rider boarded");
        helper.runAtTickTime(20, () -> {
            helper.assertTrue(pod.docked(), "docked until fire");
            helper.assertTrue(pod.getFirstPassenger() == rider, "passenger stays in pod");
            gate.fire();
            helper.assertTrue(!gate.loaded(), "ship gate cleared");
        });
        helper.runAtTickTime(45, () -> {
            helper.assertTrue(pod.getY() < 98, "pod moved below ship: " + pod.position()
                + " velocity " + pod.getDeltaMovement() + " age " + pod.tickCount);
            helper.assertTrue(pod.getFirstPassenger() == rider || pod.landed(), "rider not lost");
            helper.succeed();
        });
    }
    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void aResidentStaysWithAPistonLoadedPodOnAShip(GameTestHelper helper) {
        var deck = SableShipyardGameTests.deck(helper, new BlockPos(100, 100, 156), 3);
        var level = deck.level();
        BlockPos pos = deck.stored(deck.deck().below());
        var gate = tube(level, pos);
        var pod = place(helper, pos.above(2));
        var rider = PersonBody.RESIDENT.get().create(level);
        rider.setPos(pod.position());
        level.addFreshEntity(rider);
        Cleanup.on(helper, rider::discard);
        helper.assertTrue(rider.startRiding(pod, true), "resident boards");
        BlockPos piston = pos.above(4);
        level.setBlockAndUpdate(piston, create("mechanical_piston")
            .setValue(BlockStateProperties.FACING, Direction.DOWN)
            .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true));
        for (int i = 1; i <= 2; i++) {
            level.setBlockAndUpdate(piston.above(i), create("piston_extension_pole")
                .setValue(BlockStateProperties.FACING, Direction.DOWN));
        }
        // The motor and its actuator must remain physically connected to the Sable hull when the
        // pod and piston poles become a separate moving contraption.
        for (int i = 0; i <= 4; i++) {
            level.setBlockAndUpdate(pos.west(2).above(i), Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(piston.west(), create("creative_motor")
            .setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.succeedWhen(() -> {
            var motor = (com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity) level.getBlockEntity(piston.west());
            var actuator = (com.simibubi.create.content.contraptions.piston.MechanicalPistonBlockEntity) level.getBlockEntity(piston);
            helper.assertTrue(gate.loaded(), "piston loaded the two-cell pod: actuator="
                + (actuator == null ? level.getBlockState(piston) : actuator.getSpeed() + "/" + actuator.offset + "/" + actuator.getLastAssemblyException())
                + ", motor=" + (motor == null ? "missing" : motor.getTheoreticalSpeed()) + ", pod=" + pod.position()
                + ", source=" + level.getBlockState(pos.above(2)) + ", tube=" + level.getBlockState(pos));
            helper.assertTrue(!(level.getBlockState(pos.above(2)).getBlock() instanceof PodBlock)
                && !(level.getBlockState(pos.above(3)).getBlock() instanceof PodBlock), "pod is out of loading cells");
            helper.assertTrue(pod.getFirstPassenger() == rider && gate.pod().orElse(null) == pod,
                "the resident and original seat reached the chamber");
            var before = pod.position();
            var pose = deck.ship().logicalPose();
            pose.position().add(2, 0, 0);
            pod.tick();
            pod.positionRider(rider);
            helper.assertTrue(pod.position().distanceTo(before) > 1, "seat followed ship motion");
            helper.assertTrue(rider.getVehicle() == pod && rider.position().distanceTo(pod.position()) < 2,
                "resident followed the same seat");
        });
    }
    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void stickyPistonRetrievesTheSameSeat(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 3, 4));
        var gate = tube(level, pos);
        var pod = place(helper, pos.above(2));
        var rider = EntityType.PIG.create(level);
        rider.setPos(pod.position());
        level.addFreshEntity(rider);
        Cleanup.on(helper, rider::discard);
        helper.assertTrue(rider.startRiding(pod), "rider boards");
        BlockPos piston = pos.above(4);
        level.setBlockAndUpdate(piston, create("sticky_mechanical_piston")
            .setValue(BlockStateProperties.FACING, Direction.DOWN)
            .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true));
        for (int i = 1; i <= 2; i++) {
            level.setBlockAndUpdate(piston.above(i), create("piston_extension_pole")
                .setValue(BlockStateProperties.FACING, Direction.DOWN));
        }
        level.setBlockAndUpdate(piston.west(), create("creative_motor").setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(gate.loaded(), "sticky piston loaded pod"))
            .thenExecute(() -> ((com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity)
                level.getBlockEntity(piston.west())).generatedSpeed.setValue(-16))
            .thenWaitUntil(() -> {
                helper.assertTrue(!gate.loaded() && PodBlock.lower(level.getBlockState(pos.above(2))), "pod pulled out");
                helper.assertTrue(rider.getVehicle() == pod, "the same rider remains seated");
            }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 150)
    public static void ropePulleyLoadsARegularPod(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 3, 4));
        var gate = tube(level, pos);
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        var pod = place(helper, pos.above(2));
        BlockPos pulley = pos.above(4);
        level.setBlockAndUpdate(pulley, create("rope_pulley").setValue(BlockStateProperties.HORIZONTAL_AXIS, Direction.Axis.X));
        level.setBlockAndUpdate(pulley.west(), create("creative_motor").setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.succeedWhen(() -> {
            helper.assertTrue(gate.loaded(), "pulley lowered pod into tube");
            helper.assertTrue(gate.pod().orElse(null) == pod, "pulley retained pod seat");
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void verticalGantryLoadsARegularPod(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 3, 4));
        var gate = tube(level, pos);
        var pod = place(helper, pos.above(2));
        BlockPos top = pos.above(3).west(2);
        var start = com.simibubi.create.content.kinetics.gantry.GantryShaftBlock.Part.START;
        var middle = com.simibubi.create.content.kinetics.gantry.GantryShaftBlock.Part.MIDDLE;
        var end = com.simibubi.create.content.kinetics.gantry.GantryShaftBlock.Part.END;
        for (int i = 0; i < 3; i++) {
            level.setBlockAndUpdate(top.below(i), create("gantry_shaft")
                .setValue(BlockStateProperties.FACING, Direction.DOWN)
                .setValue(com.simibubi.create.content.kinetics.gantry.GantryShaftBlock.PART, i == 0 ? start : i == 2 ? end : middle));
        }
        var carriage = create("gantry_carriage").setValue(BlockStateProperties.FACING, Direction.EAST);
        if (com.simibubi.create.content.contraptions.gantry.GantryCarriageBlock.getValidGantryShaftAxis(carriage) != Direction.Axis.Y) {
            carriage = carriage.cycle(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
        }
        level.setBlockAndUpdate(top.east(), carriage);
        var glue = new com.simibubi.create.content.contraptions.glue.SuperGlueEntity(level,
            net.minecraft.world.phys.AABB.encapsulatingFullBlocks(top.east(), top.east(2)));
        level.addFreshEntity(glue);
        Cleanup.on(helper, glue::discard);
        level.setBlockAndUpdate(top.above(), create("creative_motor").setValue(BlockStateProperties.FACING, Direction.DOWN));
        helper.succeedWhen(() -> {
            helper.assertTrue(gate.loaded(), "gantry lowered pod");
            helper.assertTrue(gate.pod().orElse(null) == pod, "gantry retained pod seat");
        });
    }
}

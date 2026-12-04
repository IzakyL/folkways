package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.vanilla.droppod.DropPodContent;
import io.github.izakyl.folkways.vanilla.droppod.DropPodEntity;
import io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity;
import io.github.izakyl.folkways.vanilla.droppod.PodBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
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

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 700)
    public static void emptyAndBlockedGatesStillFire(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 4, 2));
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, DropPodContent.LAUNCHER.get().defaultBlockState());
        var gate = (LauncherBlockEntity) level.getBlockEntity(pos);
        gate.fire();
        helper.assertTrue(!gate.loaded(), "empty gate remains unloaded");
        var pod = place(helper, pos.above());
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
        level.setBlockAndUpdate(pos, DropPodContent.LAUNCHER.get().defaultBlockState());
        var gate = (LauncherBlockEntity) level.getBlockEntity(pos);
        var first = place(helper, pos.above());
        level.setBlockAndUpdate(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        helper.runAtTickTime(5, () -> {
            helper.assertTrue(!first.docked() && !gate.loaded(), "first pulse fired");
            place(helper, pos.above());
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
        level.setBlockAndUpdate(pos, DropPodContent.LAUNCHER.get().defaultBlockState());
        var gate = (LauncherBlockEntity) level.getBlockEntity(pos);
        var pod = place(helper, pos.above());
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
    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 80)
    public static void aResidentStaysWithAPistonLoadedPodOnAShip(GameTestHelper helper) {
        var deck = SableShipyardGameTests.deck(helper, new BlockPos(100, 100, 156), 3);
        var level = deck.level();
        BlockPos pos = deck.stored(deck.deck().below());
        level.setBlockAndUpdate(pos, DropPodContent.LAUNCHER.get().defaultBlockState());
        var gate = (LauncherBlockEntity) level.getBlockEntity(pos);
        var pod = place(helper, pos.above(2));
        var rider = PersonBody.RESIDENT.get().create(level);
        rider.setPos(pod.position());
        level.addFreshEntity(rider);
        Cleanup.on(helper, rider::discard);
        helper.assertTrue(rider.startRiding(pod, true), "resident boards");
        level.setBlockAndUpdate(pos.above(4), Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.DOWN));
        helper.runAtTickTime(20, () ->
            level.setBlockAndUpdate(pos.above(4).east(), Blocks.REDSTONE_BLOCK.defaultBlockState()));
        helper.runAtTickTime(32, () -> {
            helper.assertTrue(gate.loaded(), "piston loaded the two-cell pod");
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
            helper.succeed();
        });
    }
}

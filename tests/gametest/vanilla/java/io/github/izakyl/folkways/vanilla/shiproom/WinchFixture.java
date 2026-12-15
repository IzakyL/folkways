package io.github.izakyl.folkways.vanilla.shiproom;

import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

final class WinchFixture {
    private static BlockState create(String path) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", path)).defaultBlockState();
    }

    static void run(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pulley = helper.absolutePos(new BlockPos(6, 9, 4));
        BlockPos drum = pulley.west(2).south();
        var chassis = create("linear_chassis").setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        for (int i = 1; i <= 3; i++) level.setBlockAndUpdate(pulley.below(i), chassis);
        for (BlockPos cell : floor(pulley.below(4))) {
            level.setBlockAndUpdate(cell, chassis);
            level.setBlockAndUpdate(cell.below(4), Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(drum, ShipRoomContent.WINCH_DRUM.get().defaultBlockState());
        level.setBlockAndUpdate(drum.west(), Blocks.WAXED_CUT_COPPER.defaultBlockState());
        level.setBlockAndUpdate(pulley, create("rope_pulley")
            .setValue(BlockStateProperties.HORIZONTAL_AXIS, Direction.Axis.X));
        var shaft = create("shaft").setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        level.setBlockAndUpdate(pulley.west(), shaft);
        level.setBlockAndUpdate(pulley.west(2), create("clutch").setValue(BlockStateProperties.AXIS, Direction.Axis.X)
            .setValue(BlockStateProperties.POWERED, true));
        level.setBlockAndUpdate(pulley.west(3), create("gearshift").setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        level.setBlockAndUpdate(pulley.west(4), shaft);
        level.setBlockAndUpdate(pulley.west(5), create("creative_motor").setValue(BlockStateProperties.FACING, Direction.EAST));

        var resident = PersonBody.RESIDENT.get().create(level);
        Cleanup.on(helper, resident::discard);
        helper.startSequence().thenIdle(15).thenExecute(() -> {
            press(helper, drum, "lower");
            checkState(helper, drum, "lowering");
        }).thenWaitUntil(() -> checkState(helper, drum, "down")).thenIdle(8).thenExecute(() -> {
            helper.assertTrue(read(helper, drum, "length").equals(Value.of(3)), "basket reached ground");
            for (BlockPos cell : floor(pulley.below(7))) {
                helper.assertTrue(level.getBlockState(cell).is(chassis.getBlock()), "basket lowered at " + cell);
            }
            resident.setPos(Vec3.atBottomCenterOf(pulley.below(6).east()));
            helper.assertTrue(level.addFreshEntity(resident), "resident boarded at ground level");
            helper.assertTrue(read(helper, drum, "riders").equals(Value.of(1)), "drum counts the rider");
            press(helper, drum, "raise");
            checkState(helper, drum, "raising");
        }).thenWaitUntil(() -> checkState(helper, drum, "stowed")).thenIdle(5).thenExecute(() -> {
            helper.assertTrue(resident.position().distanceTo(Vec3.atBottomCenterOf(pulley.below(3).east())) < .5,
                "resident returned upright on deck at " + resident.position());
            for (BlockPos cell : floor(pulley.below(4))) {
                helper.assertTrue(level.getBlockState(cell).is(chassis.getBlock()), "basket raised at " + cell);
            }
        }).thenSucceed();
    }

    private static Iterable<BlockPos> floor(BlockPos centre) {
        return BlockPos.betweenClosed(centre.north().west(), centre.south().east());
    }

    private static Signal signal(GameTestHelper helper, BlockPos drum, String part) {
        var level = helper.getLevel();
        return Controls.signals(level, WorldPos.of(level, drum), ResourceLocation.parse("folkways_vanilla:winch"))
            .stream().filter(signal -> signal.part().equals(part)).findFirst().orElseThrow();
    }

    private static void press(GameTestHelper helper, BlockPos drum, String part) {
        helper.assertTrue(signal(helper, drum, part).write(helper.getLevel(), null, Value.PULSE) == Signal.Write.WRITTEN,
            "winch accepted " + part);
    }

    private static Value read(GameTestHelper helper, BlockPos drum, String key) {
        return signal(helper, drum, "lower").readings().get(key).read(helper.getLevel()).orElseThrow();
    }

    private static void checkState(GameTestHelper helper, BlockPos drum, String expected) {
        var state = read(helper, drum, "state");
        helper.assertTrue(state.equals(new Value.Text(expected)), "expected " + expected + ", got " + state
            + " at length " + read(helper, drum, "length"));
    }
}

package io.github.izakyl.folkways.core.shell.cbc;

import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.logistics.chute.ChuteBlock;
import com.simibubi.create.content.logistics.chute.ChuteBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class MagazineHoist {
    static void deliverRound(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos rack = helper.absolutePos(new BlockPos(3, 3, 3));
        BlockPos ready = rack.above(6);
        BlockPos fan = rack.east().below();
        level.setBlockAndUpdate(rack, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(ready, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(fan.below(), create("shaft").setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        level.setBlockAndUpdate(fan, create("encased_fan").setValue(BlockStateProperties.FACING, Direction.UP));
        // The junction receives air diagonally from the fan but takes items directly from the barrel below.
        var chute = create("chute");
        level.setBlockAndUpdate(fan.above(), chute);
        level.setBlockAndUpdate(rack.above(), chute.setValue(ChuteBlock.FACING, Direction.WEST)
            .setValue(ChuteBlock.SHAPE, ChuteBlock.Shape.INTERSECTION));
        for (int height = 2; height <= 5; height++) {
            level.setBlockAndUpdate(rack.above(height), chute.setValue(ChuteBlock.SHAPE, ChuteBlock.Shape.WINDOW));
        }
        level.setBlockAndUpdate(fan.below(2), create("creative_motor").setValue(BlockStateProperties.FACING, Direction.UP));
        ((CreativeMotorBlockEntity) level.getBlockEntity(fan.below(2))).generatedSpeed.setValue(128);

        var source = (BarrelBlockEntity) level.getBlockEntity(rack);
        var destination = (BarrelBlockEntity) level.getBlockEntity(ready);
        var port = (ChuteBlockEntity) level.getBlockEntity(ready.below());
        var shot = CbcGameTests.item("solid_shot");
        source.setItem(0, new ItemStack(shot));
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(port.getItem().is(shot), "round travels through the shared hoist port");
            helper.assertTrue(source.isEmpty() && destination.isEmpty(), "round in transit left the magazine");
        }).thenWaitUntil(() -> {
            helper.assertTrue(destination.getItem(0).is(shot), "round reached the ready rack");
            helper.assertTrue(destination.getItem(0).getCount() == 1 && port.getItem().isEmpty(),
                "the hoist delivered the round once");
        }).thenSucceed();
    }

    private static BlockState create(String path) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", path)).defaultBlockState();
    }
}

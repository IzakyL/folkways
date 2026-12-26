package io.github.izakyl.folkways.vanilla.mixin;

import io.github.izakyl.folkways.vanilla.farming.FarmPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CropBlock.class)
abstract class CropGrowthMixin {
    @Inject(method = "randomTick", at = @At("RETURN"))
    private void folkways$afterGrowth(BlockState before, ServerLevel level, BlockPos pos, RandomSource random,
            CallbackInfo callback) {
        BlockState after = level.getBlockState(pos);
        CropBlock plant = (CropBlock) (Object) this;
        if (after.is(plant) && plant.getAge(after) > plant.getAge(before)) {
            FarmPlatform.grown(level, pos);
        }
    }
}

package io.github.izakyl.folkways.core.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunkSection.class)
public abstract class BlockWatchSectionMixin implements BlockWatch.Attachment {

    @Unique private BlockWatch.Section folkways$watch;

    @Override
    public BlockWatch.Section folkways$watch() {
        return folkways$watch;
    }

    @Override
    public void folkways$watch(BlockWatch.Section watch) {
        folkways$watch = watch;
    }

    // Both palette writes reach this test before the counts change. In 26.x the old fluid
    // is read only for non-air blocks, so hooking that read would miss new placements.
    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)"
        + "Lnet/minecraft/world/level/block/state/BlockState;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;"
            + "isAir()Z", ordinal = 0))
    private void folkways$changed(int x, int y, int z, BlockState state, boolean lock,
                                  CallbackInfoReturnable<BlockState> result, @Local(ordinal = 1) BlockState before) {
        if (folkways$watch != null) {
            BlockWatch.changed(folkways$watch, x, y, z, before, state);
        }
    }
}

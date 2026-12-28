package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.world.api.BlockWatch;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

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

    // Both palette replacement branches have converged; neither the counts nor the chunk callbacks have run.
    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)"
        + "Lnet/minecraft/world/level/block/state/BlockState;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;"
            + "getFluidState()Lnet/minecraft/world/level/material/FluidState;", ordinal = 0),
        locals = LocalCapture.CAPTURE_FAILHARD)
    private void folkways$changed(int x, int y, int z, BlockState state, boolean lock,
                                  CallbackInfoReturnable<BlockState> result, BlockState before) {
        if (folkways$watch != null) {
            BlockWatch.changed(folkways$watch, x, y, z, before, state);
        }
    }
}

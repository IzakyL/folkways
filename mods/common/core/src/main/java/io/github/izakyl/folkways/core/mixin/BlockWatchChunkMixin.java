package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.world.api.BlockWatch;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunk.class)
public abstract class BlockWatchChunkMixin {

    // Full chunk promotion runs this on the server thread, before post-load work can write blocks.
    @Inject(method = "runPostLoad", at = @At("HEAD"))
    private void folkways$loaded(CallbackInfo callback) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        if (chunk.getLevel() instanceof ServerLevel level) {
            BlockWatch.loaded(level, chunk);
        }
    }
}

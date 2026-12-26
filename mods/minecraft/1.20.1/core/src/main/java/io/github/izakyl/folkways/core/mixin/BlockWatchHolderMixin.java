package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.world.api.WatchedChunks;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ChunkHolder.class)
public abstract class BlockWatchHolderMixin implements WatchedChunks.Loading {

    @Shadow(remap = false) private LevelChunk currentlyLoading;

    @Override
    public LevelChunk folkways$loading() {
        return currentlyLoading;
    }
}

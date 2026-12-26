package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.world.api.BlockWatch;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ServerChunkCache.class)
public abstract class BlockWatchChunkCacheMixin implements BlockWatch.ChunkLookup {

    @Shadow
    private ChunkHolder getVisibleChunkIfPresent(long chunk) {
        throw new AssertionError();
    }

    @Shadow
    @Final
    public ChunkMap chunkMap;

    @Override
    public ChunkHolder folkways$heldChunk(long chunk) {
        ChunkHolder holder = getVisibleChunkIfPresent(chunk);
        return holder != null ? holder : ((ChunkMapAccessor) chunkMap).folkways$pendingUnloads().get(chunk);
    }
}

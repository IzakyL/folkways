package io.github.izakyl.folkways.core.world.api;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

final class WatchedChunks {

    private WatchedChunks() {
    }

    static LevelChunk full(ChunkHolder holder) {
        if (holder.currentlyLoading != null) {
            return holder.currentlyLoading;
        }
        // A chunk whose tickets lapsed stays in memory below FULL and comes back without another load, so it is
        // looked up whatever its level.
        return holder.getChunkIfPresentUnchecked(ChunkStatus.FULL) instanceof LevelChunk chunk ? chunk : null;
    }
}

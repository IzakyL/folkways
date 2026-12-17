package io.github.izakyl.folkways.core.world.api;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;

public final class WatchedChunks {

    public interface Loading {
        LevelChunk folkways$loading();
    }

    private WatchedChunks() {
    }

    static LevelChunk full(ChunkHolder holder) {
        LevelChunk loading = ((Loading) holder).folkways$loading();
        if (loading != null) {
            return loading;
        }
        var ready = holder.getFutureIfPresent(ChunkStatus.FULL).getNow(null);
        return ready != null && ready.left().orElse(null) instanceof LevelChunk chunk ? chunk : null;
    }
}

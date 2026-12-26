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
        LevelChunk loading = holder instanceof Loading source ? source.folkways$loading() : null;
        if (loading != null) {
            return loading;
        }
        // A chunk whose tickets lapsed stays in memory below FULL and comes back without another load, so it is
        // looked up whatever its level.
        var ready = holder.getFutureIfPresentUnchecked(ChunkStatus.FULL).getNow(null);
        return ready != null && ready.left().orElse(null) instanceof LevelChunk chunk ? chunk : null;
    }
}

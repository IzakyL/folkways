package io.github.izakyl.folkways.core.world.internal;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** A planning view never loads missing chunks. */
interface LoadedRegion extends LevelReader {
    ServerLevel sourceLevel();

    @Override
    default ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean create) {
        return sourceLevel().getChunk(x, z, status, false);
    }
}

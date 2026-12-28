package io.github.izakyl.folkways.core.build;

import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

abstract class SketchReader implements LevelReader {
    final LevelReader world;

    SketchReader(LevelReader world) {
        this.world = world;
    }

    @Override
    public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean create) {
        return world.getChunk(x, z, status, false);
    }
}

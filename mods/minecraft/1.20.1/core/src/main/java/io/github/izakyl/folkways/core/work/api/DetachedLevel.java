package io.github.izakyl.folkways.core.work.api;

import javax.annotation.Nullable;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

interface DetachedLevel extends ServerLevelAccessor {
    @Override
    default void gameEvent(GameEvent event, Vec3 at, GameEvent.Context context) {
    }

    @Nullable
    @Override
    default ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean create) {
        return null;
    }
}

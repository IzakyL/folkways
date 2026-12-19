package io.github.izakyl.folkways.core.world.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;

public final class FieldSpawnEvents {
    private FieldSpawnEvents() {
    }

    public static void positionCheck(MobSpawnEvent.PositionCheck event) {
        var how = event.getSpawnType();
        if ((how == MobSpawnType.NATURAL || how == MobSpawnType.PATROL)
                && event.getEntity() instanceof Enemy
                && Fields.value(event.getLevel().getLevel(), Fields.SAFETY,
                    BlockPos.containing(event.getX(), event.getY(), event.getZ()), false) >= 2) {
            event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
        }
    }

    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            Fields.unload(level);
        }
    }

    public static void unloadChunk(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            Fields.unloadChunk(level, event.getChunk().getPos());
        }
    }
}

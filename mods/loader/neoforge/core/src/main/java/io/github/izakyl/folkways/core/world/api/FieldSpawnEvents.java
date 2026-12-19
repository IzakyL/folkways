package io.github.izakyl.folkways.core.world.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Enemy;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

public final class FieldSpawnEvents {
    private FieldSpawnEvents() {
    }

    public static void positionCheck(MobSpawnEvent.PositionCheck event) {
        boolean naturalOrPatrol = switch (event.getSpawnType()) {
            case NATURAL, PATROL -> true;
            default -> false;
        };
        if (naturalOrPatrol && event.getEntity() instanceof Enemy
                && Fields.value(event.getLevel().getLevel(), Fields.SAFETY,
                    BlockPos.containing(event.getX(), event.getY(), event.getZ()), false) >= 2) {
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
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

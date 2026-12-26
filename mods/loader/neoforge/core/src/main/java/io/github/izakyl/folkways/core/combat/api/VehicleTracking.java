package io.github.izakyl.folkways.core.combat.api;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

final class VehicleTracking {
    private VehicleTracking() {
    }

    static boolean watching(ServerPlayer player, Entity entity) {
        return player.serverLevel().getChunkSource().chunkMap.getPlayersWatching(entity).contains(player);
    }
}

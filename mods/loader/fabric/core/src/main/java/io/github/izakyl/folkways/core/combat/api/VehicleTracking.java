package io.github.izakyl.folkways.core.combat.api;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

final class VehicleTracking {
    private VehicleTracking() {
    }

    static boolean watching(ServerPlayer player, Entity entity) {
        return PlayerLookup.tracking(entity).contains(player);
    }
}

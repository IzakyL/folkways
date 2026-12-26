package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.internal.ColonyRegistry;
import io.github.izakyl.folkways.core.inventory.api.InventoryChanged;
import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

final class InventoryUpdates {

    private InventoryUpdates() {
    }

    static void store(InventoryChanged.Store event) {
        for (var colony : Colonies.all(event.level().getServer())) {
            colony.inventoryFeedback().changed(Stash.at(event.at()));
        }
    }

    static void resident(InventoryChanged.Resident event) {
        var entity = event.entity();
        if (entity.level() instanceof ServerLevel level) {
            Bodies.of(entity).flatMap(body -> body.colonyId())
                .flatMap(id -> Colonies.of(level.getServer(), id))
                .ifPresent(colony -> colony.inventoryFeedback().changedResident(entity.getUUID()));
        }
    }

    static void chunk(ServerLevel level, ChunkPos pos, boolean loaded) {
        boolean structure = loaded && WorldSpaces.containing(level, pos.getWorldPosition()).isPresent();
        for (var colony : ColonyRegistry.get(level.getServer()).colonies()) {
            colony.inventory().chunk(level, pos.x, pos.z, loaded);
            if (structure) {
                colony.structureLoaded(level, pos);
            }
        }
    }
}

package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.base.PlatformEvent;
import io.github.izakyl.folkways.core.inventory.api.InventoryChanged;
import io.github.izakyl.folkways.core.inventory.api.InventoryFeedback;
import io.github.izakyl.folkways.core.work.support.BreakingProgress;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;

public final class InventoryEvents {
    private InventoryEvents() {
    }

    public static void install() {
        PlatformEvent.listen(InventoryChanged.Store.class, InventoryUpdates::store);
        PlatformEvent.listen(InventoryChanged.Resident.class, InventoryUpdates::resident);
        ServerEntityEvents.EQUIPMENT_CHANGE.register((entity, slot, before, after) -> InventoryFeedback.resident(entity));
        WorldEvents.onChunkLoad((level, chunk) -> InventoryUpdates.chunk(level, chunk.getPos(), true));
        WorldEvents.onChunkUnload((level, chunk) -> InventoryUpdates.chunk(level, chunk.getPos(), false));
        WorldEvents.onLeave((level, entity) -> BreakingProgress.clear(entity));
    }
}

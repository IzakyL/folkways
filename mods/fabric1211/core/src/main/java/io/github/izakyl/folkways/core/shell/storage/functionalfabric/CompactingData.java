package io.github.izakyl.folkways.core.shell.storage.functionalfabric;

import com.koudesuk.functionalstorage.inventory.CompactingInventoryHandler;
import net.minecraft.server.level.ServerLevel;

final class CompactingData {
    private CompactingData() {
    }

    static void copy(ServerLevel level, CompactingInventoryHandler source, CompactingInventoryHandler target) {
        target.deserializeNBT(source.serializeNBT(level.registryAccess()), level.registryAccess());
    }
}

package io.github.izakyl.folkways.core.shell.storage.functional;

import com.buuz135.functionalstorage.inventory.CompactingInventoryHandler;
import net.minecraft.server.level.ServerLevel;

final class CompactingCopies {

    private CompactingCopies() {
    }

    static CompactingInventoryHandler stage(ServerLevel level, CompactingInventoryHandler handler) {
        int compactingSlots = handler.getSlots() - (handler.isVoid() ? 1 : 0);
        var staged = new CompactingInventoryHandler(compactingSlots) {
            // Newer handlers consult the level when compacting the staged inventory.
            public ServerLevel getLevel() {
                return level;
            }

            @Override
            public void onChange() {
            }

            @Override
            public float getMultiplier() {
                return handler.getMultiplier();
            }

            @Override
            public boolean isVoid() {
                return handler.isVoid();
            }

            @Override
            public boolean isCreative() {
                return handler.isCreative();
            }

            @Override
            public boolean isLocked() {
                return handler.isLocked();
            }
        };
        copy(level, handler, staged);
        return staged;
    }

    static void copy(ServerLevel level, CompactingInventoryHandler source, CompactingInventoryHandler target) {
        var registries = level.registryAccess();
        target.deserializeNBT(registries, source.serializeNBT(registries));
    }
}

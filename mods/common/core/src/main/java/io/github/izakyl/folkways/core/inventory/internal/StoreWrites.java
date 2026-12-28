package io.github.izakyl.folkways.core.inventory.internal;

import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Reverse index of physical store and alias positions, maintained by the inventory indexes. */
public final class StoreWrites {

    private static final Map<ServerLevel, Map<BlockPos, Map<InventoryIndex, Stash>>> LEVELS = new IdentityHashMap<>();

    private StoreWrites() {
    }

    static void add(InventoryIndex inventory, WorldSpaces.Block block, Stash stash) {
        LEVELS.computeIfAbsent(block.level(), ignored -> new LinkedHashMap<>())
            .computeIfAbsent(block.cell(), ignored -> new LinkedHashMap<>()).put(inventory, stash);
    }

    static void remove(InventoryIndex inventory, WorldSpaces.Block block) {
        var positions = LEVELS.get(block.level());
        if (positions == null) {
            return;
        }
        var owners = positions.get(block.cell());
        if (owners != null) {
            owners.remove(inventory);
            if (owners.isEmpty()) {
                positions.remove(block.cell());
            }
        }
        if (positions.isEmpty()) {
            LEVELS.remove(block.level());
        }
    }

    public static void changed(ServerLevel level, BlockPos pos) {
        var positions = LEVELS.get(level);
        if (positions == null) {
            return;
        }
        var owners = positions.get(pos);
        if (owners == null || !level.hasChunkAt(pos) || level.getBlockEntity(pos) == null) {
            return;
        }
        // Reading a port can revise its aliases. Do not iterate the mutable reverse index during callbacks.
        Map.copyOf(owners).forEach((inventory, stash) -> inventory.mutated(level, stash));
    }
}

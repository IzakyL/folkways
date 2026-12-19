package io.github.izakyl.folkways.core.resident.api;

import java.util.List;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/** Loader inventory types exposed by a worn kit. */
public interface KitStorage {
    interface MutableSlots extends IItemHandlerModifiable {
    }

    /** Child inventory at a path through the worn root; all mutations must enforce native restrictions. */
    default Optional<IItemHandler> children(ItemStack root, List<Integer> path) {
        return Optional.empty();
    }
}

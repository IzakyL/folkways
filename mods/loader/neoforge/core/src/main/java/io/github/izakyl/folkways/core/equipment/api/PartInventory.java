package io.github.izakyl.folkways.core.equipment.api;

import io.github.izakyl.folkways.core.resident.api.KitProviders;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/** Resolves the native inventory of a physical part at its path in a worn root. */
interface PartInventory {
    ItemStack root();

    List<Integer> path();

    default Optional<IItemHandler> children() {
        return KitProviders.provider(root()).flatMap(provider -> provider.children(root(), path()));
    }
}

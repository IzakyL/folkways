package io.github.izakyl.folkways.core.item.api;

import net.minecraft.nbt.CompoundTag;

interface NativeItemConstraints {
    ItemSpec withComponents(ItemComponents constraint);

    /** Restricts all alternatives by recursive NBT subset matching. */
    default ItemSpec withComponents(CompoundTag values) {
        return withComponents(ItemComponents.subset(values));
    }
}

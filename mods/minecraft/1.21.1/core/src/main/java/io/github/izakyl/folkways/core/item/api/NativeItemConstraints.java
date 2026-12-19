package io.github.izakyl.folkways.core.item.api;

import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPredicate;

interface NativeItemConstraints {
    ItemSpec withComponents(ItemComponents constraint);

    /** Restricts these items by a component subset; custom_data uses NBT subset matching. */
    default ItemSpec withComponents(DataComponentMap values) {
        return withComponents(ItemComponents.subset(values));
    }

    /** Component-value equality, allowing unspecified components, as a recipe predicate does. */
    default ItemSpec withComponents(DataComponentPredicate predicate) {
        return withComponents(ItemComponents.matching(predicate));
    }
}

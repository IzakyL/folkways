package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

final class WeaponItems {
    private WeaponItems() {
    }

    static ItemSpec melee() {
        return ItemSpec.of(TagKey.create(Registries.ITEM, PlatformIds.of("c", "tools/melee_weapon")));
    }

    static List<ItemStack> charged(ItemStack weapon) {
        var charged = weapon.get(DataComponents.CHARGED_PROJECTILES);
        return charged == null ? List.of() : charged.getItems();
    }
}

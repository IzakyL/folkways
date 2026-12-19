package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.Tags;

final class WeaponItems {
    private WeaponItems() {
    }

    static ItemSpec melee() {
        return ItemSpec.of(Tags.Items.MELEE_WEAPON_TOOLS);
    }

    static List<ItemStack> charged(ItemStack weapon) {
        var charged = weapon.get(DataComponents.CHARGED_PROJECTILES);
        return charged == null ? List.of() : charged.getItems();
    }
}

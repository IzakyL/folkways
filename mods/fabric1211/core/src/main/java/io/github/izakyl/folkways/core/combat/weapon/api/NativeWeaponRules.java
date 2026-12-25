package io.github.izakyl.folkways.core.combat.weapon.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;

final class NativeWeaponRules {
    static final TagKey<Item> MELEE = TagKey.create(Registries.ITEM, PlatformIds.of("c", "tools/melee_weapon"));

    private NativeWeaponRules() {
    }

    static boolean accepts(ProjectileWeaponItem item, ItemStack weapon, ItemStack ammunition) {
        return item.getAllSupportedProjectiles().test(ammunition);
    }
}

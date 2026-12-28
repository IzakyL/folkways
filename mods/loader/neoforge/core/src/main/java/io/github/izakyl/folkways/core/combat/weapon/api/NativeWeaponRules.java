package io.github.izakyl.folkways.core.combat.weapon.api;

import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.neoforged.neoforge.common.Tags;

final class NativeWeaponRules {
    static final TagKey<Item> MELEE = Tags.Items.MELEE_WEAPON_TOOLS;

    private NativeWeaponRules() {
    }

    static boolean accepts(ProjectileWeaponItem item, ItemStack weapon, ItemStack ammunition) {
        return item.getAllSupportedProjectiles(weapon).test(ammunition);
    }
}

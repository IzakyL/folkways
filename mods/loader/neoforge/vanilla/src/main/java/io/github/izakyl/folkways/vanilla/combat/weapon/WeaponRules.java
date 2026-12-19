package io.github.izakyl.folkways.vanilla.combat.weapon;

import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.neoforged.neoforge.common.Tags;

final class WeaponRules {
    static final TagKey<Item> MELEE = Tags.Items.MELEE_WEAPON_TOOLS;

    private WeaponRules() {
    }

    static boolean accepts(ProjectileWeaponItem item, ItemStack weapon, ItemStack ammunition) {
        return item.getAllSupportedProjectiles(weapon).test(ammunition);
    }
}

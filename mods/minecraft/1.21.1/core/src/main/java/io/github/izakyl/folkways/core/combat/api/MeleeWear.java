package io.github.izakyl.folkways.core.combat.api;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/** What a landed blow costs the weapon, which this game version charges in its own steps. */
final class MeleeWear {
    private MeleeWear() {
    }

    static void wear(ItemStack weapon, LivingEntity target, Mob body) {
        if (weapon.getItem().hurtEnemy(weapon, target, body)) {
            weapon.getItem().postHurtEnemy(weapon, target, body);
        }
    }
}

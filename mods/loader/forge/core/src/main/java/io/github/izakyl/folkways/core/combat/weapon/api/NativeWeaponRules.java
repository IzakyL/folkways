package io.github.izakyl.folkways.core.combat.weapon.api;

import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;

final class NativeWeaponRules {
    private NativeWeaponRules() {
    }

    static AbstractArrow arrow(BowItem bow, AbstractArrow arrow) {
        return bow.customArrow(arrow);
    }
}

package io.github.izakyl.folkways.vanilla.combat.weapon;

import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;

final class WeaponRules {
    private WeaponRules() {
    }

    static AbstractArrow arrow(BowItem bow, AbstractArrow arrow) {
        return bow.customArrow(arrow);
    }
}

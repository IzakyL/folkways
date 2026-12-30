package io.github.izakyl.folkways.core.shell.epicfight;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.Tags;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem.WeaponCategories;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.RangedWeaponCapability;

final class EpicFightWeapons {
    private EpicFightWeapons() {
    }

    static boolean melee(ItemStack stack) {
        CapabilityItem capability = EpicFightCapabilities.getItemStackCapability(stack);
        if (capability instanceof RangedWeaponCapability || capability.isWeaponCategory(WeaponCategories.RANGED)
                || capability.isWeaponCategory(WeaponCategories.SHIELD)
                || capability.isWeaponCategory(WeaponCategories.PICKAXE)
                || capability.isWeaponCategory(WeaponCategories.SHOVEL)
                || capability.isWeaponCategory(WeaponCategories.HOE)
                || capability.isWeaponCategory(WeaponCategories.NOT_WEAPON)) {
            return false;
        }
        return stack.is(Tags.Items.MELEE_WEAPON_TOOLS) || stack.getItem() instanceof AxeItem
            || !capability.isEmpty() && !capability.isWeaponCategory(WeaponCategories.FIST);
    }

    static boolean matches(Animator animator, AssetAccessor<? extends StaticAnimation> expected) {
        return animator.isPlaying(expected);
    }

    static void spentHit(ItemStack weapon, LivingEntity victim, Mob body) {
        if (!weapon.isEmpty() && weapon.getItem().hurtEnemy(weapon, victim, body)) {
            weapon.getItem().postHurtEnemy(weapon, victim, body);
        }
    }
}

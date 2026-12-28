package io.github.izakyl.folkways.core.shell.epicfight;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.Tags;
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
        if (capability instanceof RangedWeaponCapability
                || capability.getWeaponCategory() == WeaponCategories.BOW
                || capability.getWeaponCategory() == WeaponCategories.CROSSBOW
                || capability.getWeaponCategory() == WeaponCategories.SHIELD
                || capability.getWeaponCategory() == WeaponCategories.PICKAXE
                || capability.getWeaponCategory() == WeaponCategories.SHOVEL
                || capability.getWeaponCategory() == WeaponCategories.HOE
                || capability.getWeaponCategory() == WeaponCategories.NOT_WEAPON) {
            return false;
        }
        return stack.is(ItemTags.SWORDS) || stack.is(Tags.Items.TOOLS_TRIDENTS) || stack.getItem() instanceof AxeItem
            || !capability.isEmpty() && capability.getWeaponCategory() != WeaponCategories.FIST;
    }

    static boolean matches(Animator animator, AssetAccessor<? extends StaticAnimation> expected) {
        var player = animator.getPlayerFor(expected);
        return player != null && !player.isEnd() && player.getRealAnimation().get() == expected.get();
    }

    static void spentHit(ItemStack weapon, LivingEntity victim, Mob body) {
        if (!weapon.isEmpty()) {
            weapon.getItem().hurtEnemy(weapon, victim, body);
        }
    }
}

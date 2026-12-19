package io.github.izakyl.folkways.vanilla.combat.weapon;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

public final class NativeProjectiles {
    public static final TagKey<Item> MELEE = TagKey.create(Registries.ITEM,
        new ResourceLocation("folkways_vanilla", "melee_weapons"));
    static final float CROSSBOW_POWER = 1.6F;

    private NativeProjectiles() {
    }

    static boolean accepts(ProjectileWeaponItem item, ItemStack weapon, ItemStack ammunition) {
        return item.getAllSupportedProjectiles().test(ammunition);
    }

    static int chargeDuration(ItemStack weapon, Mob body) {
        return CrossbowItem.getChargeDuration(weapon);
    }

    static void release(ItemStack weapon, Mob body, int elapsed) {
        weapon.releaseUsing(body.level(), body, weapon.getUseDuration() - elapsed);
    }

    static boolean firework(ItemStack weapon) {
        return CrossbowItem.containsChargedProjectile(weapon, Items.FIREWORK_ROCKET);
    }

    static boolean multishot(ItemStack weapon) {
        return weapon.hasTag() && weapon.getTag().getList("ChargedProjectiles", Tag.TAG_COMPOUND).size() > 1;
    }

    static void wear(ItemStack weapon, LivingEntity target, Mob body) {
        weapon.getItem().hurtEnemy(weapon, target, body);
    }

    // Vanilla BowItem.releaseUsing is player-only. Use the resident's own ammunition and the bow's arrow hook.
    static void bow(ServerLevel level, Mob body, ItemStack weapon, int elapsed, LivingEntity target) {
        ItemStack ammunition = body.getProjectile(weapon);
        if (!(ammunition.getItem() instanceof ArrowItem item) || ammunition.isEmpty()) {
            return;
        }
        AbstractArrow arrow = WeaponRules.arrow((BowItem) weapon.getItem(), item.createArrow(level, ammunition, body));
        float power = BowItem.getPowerForTime(elapsed);
        arrow.shootFromRotation(body, body.getXRot(), body.getYRot(), 0, power * 3, 1);
        arrow.setCritArrow(power == 1);
        int damage = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.POWER_ARROWS, weapon);
        if (damage > 0) {
            arrow.setBaseDamage(arrow.getBaseDamage() + damage * 0.5 + 0.5);
        }
        arrow.setKnockback(EnchantmentHelper.getItemEnchantmentLevel(Enchantments.PUNCH_ARROWS, weapon));
        if (EnchantmentHelper.getItemEnchantmentLevel(Enchantments.FLAMING_ARROWS, weapon) > 0) {
            arrow.setSecondsOnFire(100);
        }
        boolean infinite = ammunition.is(Items.ARROW)
            && EnchantmentHelper.getItemEnchantmentLevel(Enchantments.INFINITY_ARROWS, weapon) > 0;
        arrow.pickup = infinite ? AbstractArrow.Pickup.CREATIVE_ONLY : AbstractArrow.Pickup.ALLOWED;
        if (level.addFreshEntity(arrow)) {
            if (!infinite) {
                ammunition.shrink(1);
            }
            weapon.hurtAndBreak(1, body, entity -> entity.broadcastBreakEvent(InteractionHand.MAIN_HAND));
            level.playSound(null, body.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 1, 1);
        }
    }

    static void crossbow(ServerLevel level, Mob body, ItemStack weapon, LivingEntity target) {
        NativeWeaponAttack.aim(body, target);
        CrossbowItem.performShooting(level, body, InteractionHand.MAIN_HAND, weapon, CROSSBOW_POWER, 1);
        CrossbowItem.setCharged(weapon, false);
    }
}

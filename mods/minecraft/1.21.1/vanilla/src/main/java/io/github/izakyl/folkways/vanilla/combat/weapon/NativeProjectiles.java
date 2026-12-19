package io.github.izakyl.folkways.vanilla.combat.weapon;

import io.github.izakyl.folkways.vanilla.person.mixin.ProjectileWeaponInvoker;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.ChargedProjectiles;

public final class NativeProjectiles {
    public static final TagKey<Item> MELEE = WeaponRules.MELEE;
    static final float CROSSBOW_POWER = CrossbowItem.MOB_ARROW_POWER;

    private NativeProjectiles() {
    }

    static boolean accepts(ProjectileWeaponItem item, ItemStack weapon, ItemStack ammunition) {
        return WeaponRules.accepts(item, weapon, ammunition);
    }

    static int chargeDuration(ItemStack weapon, Mob body) {
        return CrossbowItem.getChargeDuration(weapon, body);
    }

    static void release(ItemStack weapon, Mob body, int elapsed) {
        int remaining = weapon.getUseDuration(body) - elapsed;
        // The attack clock can reach full charge before the mob's final use tick. Newer crossbows
        // load on that tick, while 1.21.1 still loads on release.
        if (!CrossbowItem.isCharged(weapon)) {
            weapon.onUseTick(body.level(), body, remaining);
        }
        weapon.releaseUsing(body.level(), body, remaining);
    }

    static boolean firework(ItemStack weapon) {
        return weapon.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY)
            .getItems().stream().anyMatch(stack -> stack.is(Items.FIREWORK_ROCKET));
    }

    static boolean multishot(ItemStack weapon) {
        return weapon.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY)
            .getItems().size() > 1;
    }

    static void wear(ItemStack weapon, LivingEntity target, Mob body) {
        if (weapon.getItem().hurtEnemy(weapon, target, body)) {
            weapon.getItem().postHurtEnemy(weapon, target, body);
        }
    }

    static void bow(ServerLevel level, Mob body, ItemStack weapon, int elapsed, LivingEntity target) {
        List<ItemStack> projectiles = ProjectileWeaponInvoker.folkways$draw(weapon, body.getProjectile(weapon), body);
        if (!projectiles.isEmpty()) {
            ((ProjectileWeaponInvoker) weapon.getItem()).folkways$shoot(level, body, InteractionHand.MAIN_HAND,
                weapon, projectiles, BowItem.getPowerForTime(elapsed) * 3, 1, elapsed >= BowItem.MAX_DRAW_DURATION, target);
        }
    }

    static void crossbow(ServerLevel level, Mob body, ItemStack weapon, LivingEntity target) {
        ((CrossbowItem) weapon.getItem()).performShooting(level, body, InteractionHand.MAIN_HAND, weapon,
            CROSSBOW_POWER, 1, target);
    }
}

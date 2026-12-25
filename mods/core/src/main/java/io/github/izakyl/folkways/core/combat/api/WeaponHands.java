package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * A body that transfers a real pack item to its main hand and owns the active attack. The defaults describe a
 * plain fighter; a body whose blows, reach or choice of weapon differ answers for itself.
 */
public interface WeaponHands extends Body {
    /** The hands of this entity's body, whether the entity is the body itself or an adapted mob. */
    static Optional<WeaponHands> of(Entity entity) {
        if (entity instanceof WeaponHands hands) {
            return Optional.of(hands);
        }
        return entity == null ? Optional.empty() : Bodies.of(entity)
            .filter(WeaponHands.class::isInstance).map(WeaponHands.class::cast);
    }

    boolean weaponDrawn();

    boolean hasActiveAttack();

    boolean isActiveAttack(WeaponAttack attack);

    boolean drawWeapon(int packSlot);

    void holsterWeapon();

    void beginAttack(WeaponAttack attack);

    void endAttack(WeaponAttack attack);

    /** Stops the active attack and puts the drawn weapon away. */
    default void stopCombat() {
        holsterWeapon();
    }

    /** Whether this body can fight with the weapon at all, whatever its ammunition. */
    default boolean wields(ItemStack weapon) {
        return true;
    }

    /** Whether this body fights without a weapon when it has none it can use. */
    default boolean fightsBarehanded() {
        return false;
    }

    /** Whether nothing Folkways handles is in the way of a blow without a weapon. */
    default boolean handsFree() {
        return mob().getMainHandItem().isEmpty();
    }

    /** Whether only an equipment profile arms this body; otherwise, without one, it uses melee weapons it carries. */
    default boolean armedByProfile() {
        return true;
    }

    /** Whether this body can crew a weapon that stands on its own, such as a mortar. */
    default boolean mansWeapons() {
        return true;
    }

    /** Reach added to every melee weapon, such as from the saddle. */
    default double meleeReach() {
        return 0;
    }

    /** One melee blow with whatever the main hand holds, including the weapon's wear. */
    default void strike(LivingEntity target) {
        if (mob().doHurtTarget(target)) {
            wearWeapon(target);
        }
    }

    /** What a landed blow costs the weapon, for bodies whose own attack does not charge it. */
    default void wearWeapon(LivingEntity target) {
        ItemStack weapon = mob().getMainHandItem();
        if (!weapon.isEmpty() && weapon.getItem().hurtEnemy(weapon, target, mob())) {
            weapon.getItem().postHurtEnemy(weapon, target, mob());
        }
    }
}

package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.resident.api.Bodies;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;

/** Explicit attack orders from players and server extensions. Automatic hostility is independent. */
public final class Targets {

    private Targets() {
    }

    public static boolean explicitlyAttackable(Entity target,
                                               LivingEntity resident, LivingEntity commander) {
        if (target instanceof Mob mob) {
            return explicitlyAttackable(mob, resident, commander);
        }
        return Vehicles.of(target).isPresent() && !ColonyDamage.sameColony(resident, target)
            && target.isAlive() && !target.isRemoved()
            && target.level() == resident.level() && target.level() == commander.level()
            && !target.isAlliedTo(resident) && !target.isAlliedTo(commander)
            && target.getPassengers().stream().allMatch(passenger -> passenger instanceof Mob mob
                && explicitlyAttackable(mob, resident, commander));
    }

    /** A resident may be singled out only from another colony. Unaffiliated residents stay protected. */
    public static boolean explicitlyAttackable(Mob mob, LivingEntity resident, LivingEntity commander) {
        return mob != resident
            && mob != commander
            && mob.level() == resident.level()
            && mob.level() == commander.level()
            && mob.isAlive()
            && !mob.isRemoved()
            && !ColonyDamage.sameColony(resident, mob)
            && (Bodies.of(mob).isEmpty()
                || Bodies.colonyOf(mob).isPresent() && ColonyDamage.party(resident).isPresent())
            && !mob.isAlliedTo(resident)
            && !resident.isAlliedTo(mob)
            && !mob.isAlliedTo(commander)
            && !commander.isAlliedTo(mob)
            && (!(mob instanceof TamableAnimal tame) || !tame.isOwnedBy(commander));
    }
}

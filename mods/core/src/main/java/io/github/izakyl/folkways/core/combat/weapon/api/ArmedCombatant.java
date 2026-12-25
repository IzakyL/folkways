package io.github.izakyl.folkways.core.combat.weapon.api;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.combat.api.Combatant;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.combat.api.WeaponAttack;
import io.github.izakyl.folkways.core.combat.api.WeaponHands;
import io.github.izakyl.folkways.core.combat.api.WeaponRules;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfile;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.facility.api.Lease;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.work.api.Seating;
import io.github.izakyl.folkways.core.work.api.Worker;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * Core's combatant: residents fight with the weapons they carry. A gameplay module extends it to add what only its
 * residents know, such as mounts, fear or whom they count as hostile, and installs its own in its place.
 */
public class ArmedCombatant implements Combatant {

    @Override
    public boolean freeToCommand(Mob mob) {
        return !mob.isPassenger() || Seating.holds(mob)
            || Bodies.of(mob)
                .filter(body -> Vehicles.of(mob.getVehicle())
                    .filter(provider -> provider.ownsSeat(body)).isPresent()).isPresent();
    }

    @Override
    public boolean engaged(Body body) {
        return WeaponHands.of(body.mob()).filter(WeaponHands::weaponDrawn).isPresent();
    }

    @Override
    public void disengage(Body body) {
        Lease.release(body.id());
        Seating.rise(body.mob());
        stand(body);
    }

    @Override
    public void stand(Body body) {
        WeaponHands.of(body.mob()).ifPresent(WeaponHands::stopCombat);
    }

    @Override
    public double range(Worker who) {
        return PersonalWeapons.range(who);
    }

    @Override
    public double range(Worker who, LivingEntity target) {
        return PersonalWeapons.range(who, target);
    }

    @Override
    public boolean ranged(Worker who, LivingEntity target) {
        return PersonalWeapons.ranged(who, target);
    }

    @Override
    public WeaponAttack select(Worker who, LivingEntity target, WeaponAttack current) {
        return PersonalWeapons.select(who, target, current);
    }

    @Override
    public double range(Worker who, Entity target) {
        return PersonalWeapons.range(who, target);
    }

    @Override
    public boolean ranged(Worker who, Entity target) {
        return PersonalWeapons.ranged(who, target);
    }

    @Override
    public WeaponAttack select(Worker who, Entity target, WeaponAttack current) {
        return PersonalWeapons.select(who, target, current);
    }

    @Override
    public Map<String, Component> weapons(Body body) {
        var weapons = new LinkedHashMap<>(Combatant.super.weapons(body));
        if (body.mob().level() instanceof ServerLevel level) {
            body.colonyId().flatMap(id -> Colonies.of(level.getServer(), id))
                .flatMap(colony -> EquipmentProfiles.of(colony).assigned(body.id()))
                .ifPresent(profile -> profile.entries().stream().filter(EquipmentProfile.Entry::weapon)
                    .flatMap(entry -> EquipmentProfile.samples(entry.items()).stream())
                    .forEach(stack -> weapons.putIfAbsent(WeaponRules.category(stack), stack.getHoverName())));
        }
        return Map.copyOf(weapons);
    }
}

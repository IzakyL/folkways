package io.github.izakyl.folkways.vanilla.patrol;

import io.github.izakyl.folkways.core.combat.api.Combatant;
import io.github.izakyl.folkways.core.combat.api.LoadoutRegistry;
import io.github.izakyl.folkways.core.equipment.api.EquipmentSuppliers;
import io.github.izakyl.folkways.core.equipment.api.Mannequins;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.vanilla.combat.ThreatIndex;
import io.github.izakyl.folkways.vanilla.combat.VanillaCombatant;
import io.github.izakyl.folkways.vanilla.combat.weapon.MountGear;
import io.github.izakyl.folkways.vanilla.combat.weapon.PatrolGear;
import io.github.izakyl.folkways.vanilla.combat.weapon.ResidentWeapons;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import java.util.Comparator;
import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;

final class PatrolCombat {
    private PatrolCombat() {
    }

    static void install() {
        Combatant.install(new VanillaCombatant());
        ResidentWeapons.install();
        LoadoutRegistry.install();
        MountGear.install();
        ThreatIndex.install();
        EquipmentSuppliers.register(PatrolGear.ID, new PatrolGear());
        EquipmentSuppliers.listen((colony, resident) ->
            PatrolContent.suppliesOf(colony).ifPresent(supplies -> supplies.invalidate(resident)));
        Mannequins.register(PatrolCombat::mannequin);
    }

    static void damage(Entity target, Entity attacker, float amount, Consumer<Float> apply) {
        if (target instanceof Enemy && attacker != null) {
            var source = Bodies.of(attacker);
            if (source.isPresent()) {
                amount = (float) (amount * (1 + source.get().effects().value(PatrolContent.DAMAGE)));
                apply.accept(amount);
            }
        }
        if (attacker instanceof Enemy) {
            var victim = Bodies.of(target);
            if (victim.isPresent()) {
                apply.accept((float) (amount * (1 - victim.get().effects().value(PatrolContent.DEFENCE))));
            }
        }
    }

    // The equipment page's figure: a resident wearing the pool's first skin, the same one every time it opens.
    private static LivingEntity mannequin(Level level) {
        ResidentEntity body = PersonBody.RESIDENT.get().create(level);
        if (body != null) {
            ResidentLooks.keysInPool(level.registryAccess()).stream()
                .sorted(Comparator.comparing(key -> key.location().toString()))
                .filter(key -> ResidentLooks.entry(level.registryAccess(), key)
                    .filter(look -> look.appearance() instanceof ResidentLook.Skin).isPresent())
                .findFirst().ifPresent(body::setLookId);
        }
        return body;
    }
}

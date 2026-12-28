package io.github.izakyl.folkways.core.shell.tacz;

import com.tacz.guns.entity.EntityKineticBullet;
import io.github.izakyl.folkways.core.combat.api.ColonyDamage;
import io.github.izakyl.folkways.core.combat.api.Loadouts;
import io.github.izakyl.folkways.core.combat.api.Weapons;
import io.github.izakyl.folkways.core.world.api.WorldEvents;

final class TaczPlugin {

    private TaczPlugin() {
    }

    static void install() {
        ColonyDamage.registerSource(entity -> entity instanceof EntityKineticBullet bullet ? bullet.getOwner() : null);
        WorldEvents.onJoin((level, entity) -> {
            if (entity instanceof EntityKineticBullet bullet) {
                ColonyDamage.party(bullet.getOwner()).ifPresent(id -> ColonyDamage.mark(bullet, id));
            }
        });
    }

    static void registerWeapons() {
        Weapons.register(TaczLoadouts.ID, new TaczWeaponAdapter());
        Loadouts.register(TaczLoadouts.ID, new TaczLoadouts());
    }
}

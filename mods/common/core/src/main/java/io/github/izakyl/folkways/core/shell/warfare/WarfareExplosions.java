package io.github.izakyl.folkways.core.shell.warfare;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import io.github.izakyl.folkways.core.combat.api.ColonyDamage;
import net.minecraft.world.entity.Entity;

final class WarfareExplosions {

    private WarfareExplosions() {
    }

    static void joined(Entity entity) {
        if (entity instanceof ProjectileEntity projectile) {
            var owner = projectile.getOwner();
            if (owner != null) {
                ColonyDamage.party(owner.getVehicle()).or(() -> ColonyDamage.party(owner))
                    .ifPresent(id -> ColonyDamage.mark(projectile, id));
            }
        }
    }
}

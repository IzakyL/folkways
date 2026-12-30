package io.github.izakyl.folkways.core.combat.api;

import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;

public final class ColonyDamageEvents {
    private ColonyDamageEvents() {
    }

    public static void install() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) ->
            !ColonyDamage.friendly(victim, source));
    }

    /** Exclude allies before the blast applies knockback as well as damage. */
    public static List<Entity> affected(Explosion explosion, List<Entity> entities) {
        Entity direct = explosion.getDirectSourceEntity();
        Entity causing = explosion.getIndirectSourceEntity();
        entities.removeIf(entity -> ColonyDamage.friendly(entity, direct, causing));
        return entities;
    }
}

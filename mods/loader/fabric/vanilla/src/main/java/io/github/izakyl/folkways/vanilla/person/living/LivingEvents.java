package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.world.api.WorldEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;

public final class LivingEvents {
    private LivingEvents() {
    }

    public static void register() {
        DynamicRegistries.registerSynced(ImmigrationTier.REGISTRY, ImmigrationTier.CODEC);
        ServerLivingEntityEvents.AFTER_DEATH.register(LivingContent::monsterSlain);
        WorldEvents.onLeave(LivingContent::petRemoved);
    }
}

package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class ColonyDamageEvents {
    private ColonyDamageEvents() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void incoming(LivingIncomingDamageEvent event) {
        if (ColonyDamage.friendly(event.getEntity(), event.getSource())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void detonate(ExplosionEvent.Detonate event) {
        var explosion = event.getExplosion();
        event.getAffectedEntities().removeIf(entity ->
            ColonyDamage.friendly(entity, explosion.getDirectSourceEntity(), explosion.getIndirectSourceEntity()));
    }
}

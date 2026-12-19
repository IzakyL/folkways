package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.level.ExplosionEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class ColonyDamageEvents {
    private ColonyDamageEvents() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void incoming(LivingAttackEvent event) {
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

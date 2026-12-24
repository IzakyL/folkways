package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID)
final class PodPassengerProtection {
    @SubscribeEvent
    public static void damage(LivingIncomingDamageEvent event) {
        if (event.getEntity().getVehicle() instanceof DropPodEntity pod && !pod.landed()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void dismount(EntityMountEvent event) {
        if (event.isDismounting() && event.getEntityBeingMounted() instanceof DropPodEntity pod
            && !pod.docked() && !pod.landed() && pod.isAlive()) {
            event.setCanceled(true);
        }
    }
}

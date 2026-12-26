package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.world.api.WorldEvents;
import io.github.izakyl.folkways.vanilla.person.ForgeImmigration;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.level.SleepFinishedTimeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.registries.DataPackRegistryEvent;

public final class LivingEvents {
    private LivingEvents() {
    }

    public static void registerImmigration(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(ImmigrationTier.REGISTRY, ImmigrationTier.CODEC, ImmigrationTier.CODEC);
    }

    public static void register() {
        LivingPlatform.immigration = ForgeImmigration::busy;
        MinecraftForge.EVENT_BUS.addListener(LivingEvents::damaged);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingEvents::monsterSlain);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingEvents::sleepFinished);
        WorldEvents.onLeave(LivingContent::petRemoved);
    }

    private static void damaged(LivingDamageEvent event) {
        LivingContent.damaged(event.getEntity(), event.getSource(), event.getAmount());
    }

    private static void monsterSlain(LivingDeathEvent event) {
        if (!event.isCanceled()) {
            LivingContent.monsterSlain(event.getEntity(), event.getSource());
        }
    }

    private static void sleepFinished(SleepFinishedTimeEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            LivingContent.sleepFinished(level, event.getNewTime() - level.getDayTime());
        }
    }
}

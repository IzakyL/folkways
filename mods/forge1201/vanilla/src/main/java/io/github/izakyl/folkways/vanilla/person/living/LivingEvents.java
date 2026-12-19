package io.github.izakyl.folkways.vanilla.person.living;

import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.registries.DataPackRegistryEvent;

public final class LivingEvents {
    private LivingEvents() {
    }

    public static void registerImmigration(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(ImmigrationTier.REGISTRY, ImmigrationTier.CODEC, ImmigrationTier.CODEC);
    }

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(LivingEvents::damaged);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingEvents::monsterSlain);
        MinecraftForge.EVENT_BUS.addListener(LivingEvents::petRemoved);
    }

    static void registerUnloads() {
        MinecraftForge.EVENT_BUS.addListener(LivingEvents::unloadChunk);
        MinecraftForge.EVENT_BUS.addListener(LivingEvents::unloadLevel);
    }

    private static void damaged(LivingDamageEvent event) {
        LivingContent.damaged(event.getEntity(), event.getSource(), event.getAmount());
    }

    private static void monsterSlain(LivingDeathEvent event) {
        if (!event.isCanceled()) {
            LivingContent.monsterSlain(event.getEntity(), event.getSource());
        }
    }

    private static void petRemoved(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            LivingContent.petRemoved(level, event.getEntity());
        }
    }

    private static void unloadChunk(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            DiningTables.unloadChunk(level, event.getChunk().getPos());
        }
    }

    private static void unloadLevel(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            DiningTables.unloadLevel(level);
        }
    }
}

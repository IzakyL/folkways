package io.github.izakyl.folkways.vanilla.person.living;

import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

public final class LivingEvents {
    private LivingEvents() {
    }

    public static void registerImmigration(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(ImmigrationTier.REGISTRY, ImmigrationTier.CODEC, ImmigrationTier.CODEC);
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(LivingEvents::damaged);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingEvents::monsterSlain);
        NeoForge.EVENT_BUS.addListener(LivingEvents::petRemoved);
    }

    static void registerUnloads() {
        NeoForge.EVENT_BUS.addListener(LivingEvents::unloadChunk);
        NeoForge.EVENT_BUS.addListener(LivingEvents::unloadLevel);
    }

    private static void damaged(LivingDamageEvent.Post event) {
        LivingContent.damaged(event.getEntity(), event.getSource(), event.getNewDamage());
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

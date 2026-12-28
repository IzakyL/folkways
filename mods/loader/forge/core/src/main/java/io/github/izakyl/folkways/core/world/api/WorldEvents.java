package io.github.izakyl.folkways.core.world.api;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.TickEvent.LevelTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;

/** Server-side lifecycle hooks. Listener order follows the loader's event bus. */
public final class WorldEvents {
    private WorldEvents() {
    }

    public static void onUnload(Consumer<ServerLevel> listener) {
        MinecraftForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                listener.accept(level);
            }
        });
    }

    public static void beforeTick(Consumer<ServerLevel> listener) {
        MinecraftForge.EVENT_BUS.addListener((LevelTickEvent event) -> {
            if (event.phase == Phase.START && event.level instanceof ServerLevel level) {
                listener.accept(level);
            }
        });
    }

    public static void afterTick(Consumer<ServerLevel> listener) {
        MinecraftForge.EVENT_BUS.addListener((LevelTickEvent event) -> {
            if (event.phase == Phase.END && event.level instanceof ServerLevel level) {
                listener.accept(level);
            }
        });
    }

    public static void onJoin(BiConsumer<ServerLevel, Entity> listener) {
        MinecraftForge.EVENT_BUS.addListener((EntityJoinLevelEvent event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                listener.accept(level, event.getEntity());
            }
        });
    }

    public static void onLeave(BiConsumer<ServerLevel, Entity> listener) {
        MinecraftForge.EVENT_BUS.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                listener.accept(level, event.getEntity());
            }
        });
    }

    public static void onChunkLoad(BiConsumer<ServerLevel, ChunkAccess> listener) {
        MinecraftForge.EVENT_BUS.addListener((ChunkEvent.Load event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                listener.accept(level, event.getChunk());
            }
        });
    }

    public static void onChunkUnload(BiConsumer<ServerLevel, ChunkAccess> listener) {
        MinecraftForge.EVENT_BUS.addListener((ChunkEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                listener.accept(level, event.getChunk());
            }
        });
    }

    public static void onDeath(BiConsumer<ServerLevel, Entity> listener) {
        MinecraftForge.EVENT_BUS.addListener((LivingDeathEvent event) -> {
            if (event.getEntity().level() instanceof ServerLevel level) {
                listener.accept(level, event.getEntity());
            }
        });
    }

    public static void afterEntityTick(BiConsumer<ServerLevel, Entity> listener) {
        MinecraftForge.EVENT_BUS.addListener((LivingEvent.LivingTickEvent event) -> {
            if (event.getEntity().level() instanceof ServerLevel level) {
                listener.accept(level, event.getEntity());
            }
        });
    }

    public static void onTagsReloaded(Runnable listener) {
        MinecraftForge.EVENT_BUS.addListener((TagsUpdatedEvent event) -> {
            if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
                listener.run();
            }
        });
    }
}

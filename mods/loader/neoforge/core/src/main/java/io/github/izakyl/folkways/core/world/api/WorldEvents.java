package io.github.izakyl.folkways.core.world.api;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Server-side lifecycle hooks. Listener order follows the loader's event bus. */
public final class WorldEvents {
    private WorldEvents() {
    }

    public static void onUnload(Consumer<ServerLevel> listener) {
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                listener.accept(level);
            }
        });
    }

    public static void beforeTick(Consumer<ServerLevel> listener) {
        NeoForge.EVENT_BUS.addListener(LevelTickEvent.Pre.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                listener.accept(level);
            }
        });
    }

    public static void afterTick(Consumer<ServerLevel> listener) {
        NeoForge.EVENT_BUS.addListener(LevelTickEvent.Post.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                listener.accept(level);
            }
        });
    }

    public static void onJoin(BiConsumer<ServerLevel, Entity> listener) {
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                listener.accept(level, event.getEntity());
            }
        });
    }

    public static void onLeave(BiConsumer<ServerLevel, Entity> listener) {
        NeoForge.EVENT_BUS.addListener(EntityLeaveLevelEvent.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                listener.accept(level, event.getEntity());
            }
        });
    }

    public static void onChunkLoad(BiConsumer<ServerLevel, ChunkAccess> listener) {
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Load.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                listener.accept(level, event.getChunk());
            }
        });
    }

    public static void onChunkUnload(BiConsumer<ServerLevel, ChunkAccess> listener) {
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Unload.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                listener.accept(level, event.getChunk());
            }
        });
    }

    public static void onDeath(BiConsumer<ServerLevel, Entity> listener) {
        NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, event -> {
            if (event.getEntity().level() instanceof ServerLevel level) {
                listener.accept(level, event.getEntity());
            }
        });
    }

    public static void afterEntityTick(BiConsumer<ServerLevel, Entity> listener) {
        NeoForge.EVENT_BUS.addListener(EntityTickEvent.Post.class, event -> {
            if (event.getEntity().level() instanceof ServerLevel level) {
                listener.accept(level, event.getEntity());
            }
        });
    }

    public static void onTagsReloaded(Runnable listener) {
        NeoForge.EVENT_BUS.addListener(TagsUpdatedEvent.class, event -> {
            if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
                listener.run();
            }
        });
    }
}

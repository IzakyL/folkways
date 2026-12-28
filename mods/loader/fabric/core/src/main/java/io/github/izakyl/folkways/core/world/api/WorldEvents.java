package io.github.izakyl.folkways.core.world.api;

import io.github.izakyl.folkways.core.world.api.WorldEvents;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.ChunkAccess;

public final class WorldEvents {
    private static final List<BiConsumer<ServerLevel, Entity>> AFTER_ENTITY_TICK = new CopyOnWriteArrayList<>();

    private WorldEvents() {
    }

    public static void onUnload(Consumer<ServerLevel> listener) {
        ServerWorldEvents.UNLOAD.register((server, level) -> listener.accept(level));
    }

    public static void beforeTick(Consumer<ServerLevel> listener) {
        ServerTickEvents.START_WORLD_TICK.register(listener::accept);
    }

    public static void afterTick(Consumer<ServerLevel> listener) {
        ServerTickEvents.END_WORLD_TICK.register(listener::accept);
    }

    public static void onJoin(BiConsumer<ServerLevel, Entity> listener) {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> listener.accept(level, entity));
    }

    public static void onLeave(BiConsumer<ServerLevel, Entity> listener) {
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> listener.accept(level, entity));
    }

    public static void onChunkLoad(BiConsumer<ServerLevel, ChunkAccess> listener) {
        ServerChunkEvents.CHUNK_LOAD.register(listener::accept);
    }

    public static void onChunkUnload(BiConsumer<ServerLevel, ChunkAccess> listener) {
        ServerChunkEvents.CHUNK_UNLOAD.register(listener::accept);
    }

    public static void onDeath(BiConsumer<ServerLevel, Entity> listener) {
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity.level() instanceof ServerLevel level) {
                listener.accept(level, entity);
            }
        });
    }

    public static void afterEntityTick(BiConsumer<ServerLevel, Entity> listener) {
        AFTER_ENTITY_TICK.add(listener);
    }

    public static void entityTicked(ServerLevel level, Entity entity) {
        for (var listener : AFTER_ENTITY_TICK) {
            listener.accept(level, entity);
        }
    }

    public static void onTagsReloaded(Runnable listener) {
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
            if (!client) {
                listener.run();
            }
        });
    }
}

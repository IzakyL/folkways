package io.github.izakyl.folkways.assistant.sandbox;

import io.github.izakyl.folkways.assistant.AssistantMod;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = AssistantMod.ID)
public final class SandboxPlatform {
    static final ChunkProgressListener QUIET = new ChunkProgressListener() {
        @Override
        public void updateSpawnPos(ChunkPos center) {
        }

        @Override
        public void onStatusChange(ChunkPos chunk, @Nullable ChunkStatus status) {
        }

        @Override
        public void start() {
        }

        @Override
        public void stop() {
        }
    };

    private SandboxPlatform() {
    }

    static void hold(ServerLevel level, ChunkPos chunk) {
        level.getChunkSource().addRegionTicket(Sandbox.TICKET, chunk, 2, chunk, true);
    }

    static void release(ServerLevel level, ChunkPos chunk) {
        level.getChunkSource().removeRegionTicket(Sandbox.TICKET, chunk, 2, chunk, true);
    }

    static LevelStorageSource.LevelStorageAccess storage(MinecraftServer server) {
        return ObfuscationReflectionHelper.getPrivateValue(
            MinecraftServer.class, server, "storageSource");
    }

    static void register(MinecraftServer server, ServerLevel level) {
        server.forgeGetWorldMap().put(Sandbox.LEVEL, level);
        server.markWorldsDirty();
        NeoForge.EVENT_BUS.post(new LevelEvent.Load(level));
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Pre event) {
        Sandbox.tick();
    }

    // Lowest priority, so a copy refused here has already been seen by everyone else's listeners.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void joining(EntityJoinLevelEvent event) {
        if (!Sandbox.admits(event.getLevel(), event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void exploding(ExplosionEvent.Start event) {
        if (Sandbox.is(event.getLevel())) {
            event.setCanceled(true);
            Sandbox.suppressedExplosion();
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        Sandbox.stopping();
    }
}

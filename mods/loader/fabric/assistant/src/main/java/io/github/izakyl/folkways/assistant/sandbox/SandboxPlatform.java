package io.github.izakyl.folkways.assistant.sandbox;

import io.github.izakyl.folkways.assistant.mixin.ServerLevelsAccessor;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelStorageSource;

public final class SandboxPlatform {
    static final ChunkProgressListener QUIET = SandboxProgress.completed();

    private SandboxPlatform() {
    }

    public static void install() {
        ServerTickEvents.START_SERVER_TICK.register(server -> Sandbox.tick());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> Sandbox.stopping());
    }

    static void hold(ServerLevel level, ChunkPos chunk) {
        level.getChunkSource().addRegionTicket(Sandbox.TICKET, chunk, 2, chunk);
    }

    static void release(ServerLevel level, ChunkPos chunk) {
        level.getChunkSource().removeRegionTicket(Sandbox.TICKET, chunk, 2, chunk);
    }

    static LevelStorageSource.LevelStorageAccess storage(MinecraftServer server) {
        return ((ServerLevelsAccessor) server).folkways$storage();
    }

    static void register(MinecraftServer server, ServerLevel level) {
        ((ServerLevelsAccessor) server).folkways$levels().put(Sandbox.LEVEL, level);
        ServerWorldEvents.LOAD.invoker().onWorldLoad(server, level);
    }

    public static boolean admits(Level level, Entity entity) {
        return Sandbox.admits(level, entity);
    }

    public static void suppressedExplosion() {
        Sandbox.suppressedExplosion();
    }
}

package io.github.izakyl.folkways.core.shell;

import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

public final class GearEvents {
    private GearEvents() {
    }

    public static boolean client() {
        return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT && Client.onRenderThread();
    }

    private static final class Client {
        static boolean onRenderThread() {
            return net.minecraft.client.Minecraft.getInstance().isSameThread();
        }
    }

    public static void onReload(Consumer<Body> reload) {
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            if (success) {
                for (var level : server.getAllLevels()) {
                    for (var entity : level.getAllEntities()) {
                        Bodies.of(entity).ifPresent(reload);
                    }
                }
            }
        });
    }

    public static void afterJoin(BiConsumer<ServerLevel, Entity> listener) {
        WorldEvents.onJoin(listener);
    }
}

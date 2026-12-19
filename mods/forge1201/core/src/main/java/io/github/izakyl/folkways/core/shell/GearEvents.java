package io.github.izakyl.folkways.core.shell;

import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.util.thread.EffectiveSide;

public final class GearEvents {
    private GearEvents() {
    }

    public static boolean client() {
        return EffectiveSide.get() == LogicalSide.CLIENT;
    }

    public static void onReload(Consumer<Body> reload) {
        MinecraftForge.EVENT_BUS.addListener(
            EventPriority.LOWEST,
            (OnDatapackSyncEvent event) -> {
                if (event.getPlayer() != null) {
                    return;
                }
                for (var level : event.getPlayerList().getServer().getAllLevels()) {
                    for (var entity : level.getAllEntities()) {
                        Bodies.of(entity).ifPresent(reload);
                    }
                }
            });
    }

    public static void afterJoin(BiConsumer<ServerLevel, Entity> listener) {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, (EntityJoinLevelEvent event) -> {
            if (event.getLevel() instanceof ServerLevel level && !event.isCanceled()) {
                listener.accept(level, event.getEntity());
            }
        });
    }
}

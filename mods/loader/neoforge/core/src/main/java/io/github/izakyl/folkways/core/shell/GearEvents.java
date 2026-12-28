package io.github.izakyl.folkways.core.shell;

import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.LogicalSide;
import net.neoforged.fml.util.thread.EffectiveSide;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

public final class GearEvents {
    private GearEvents() {
    }

    public static boolean client() {
        return EffectiveSide.get() == LogicalSide.CLIENT;
    }

    public static void onReload(Consumer<Body> reload) {
        NeoForge.EVENT_BUS.addListener(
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
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (EntityJoinLevelEvent event) -> {
            if (event.getLevel() instanceof ServerLevel level && !event.isCanceled()) {
                listener.accept(level, event.getEntity());
            }
        });
    }
}

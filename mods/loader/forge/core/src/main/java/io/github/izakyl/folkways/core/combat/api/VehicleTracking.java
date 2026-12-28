package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/** Unclaimed vehicles are selectable only after the server starts sending them to the player. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class VehicleTracking {
    private static final Map<ServerPlayer, Set<Entity>> TRACKED = new WeakHashMap<>();

    private VehicleTracking() {
    }

    static boolean watching(ServerPlayer player, Entity entity) {
        return TRACKED.getOrDefault(player, Set.of()).contains(entity);
    }

    @SubscribeEvent
    public static void track(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TRACKED.computeIfAbsent(player, key -> Collections.newSetFromMap(new WeakHashMap<>())).add(event.getTarget());
        }
    }

    @SubscribeEvent
    public static void untrack(PlayerEvent.StopTracking event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Set<Entity> tracked = TRACKED.get(player);
            if (tracked != null) {
                tracked.remove(event.getTarget());
            }
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        TRACKED.remove(event.getEntity());
    }
}

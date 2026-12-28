package io.github.izakyl.folkways.core.colony.charter;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.engine.net.CurrentColonyPacket;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysPlayerAttachments;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class PlayerChoice {
    private PlayerChoice() {
    }

    static void set(ServerPlayer player, Optional<UUID> colony) {
        player.setData(FolkwaysPlayerAttachments.CURRENT_COLONY, colony);
    }

    static Optional<UUID> get(ServerPlayer player) {
        return player.getData(FolkwaysPlayerAttachments.CURRENT_COLONY);
    }

    static void send(ServerPlayer player, Optional<UUID> colony) {
        PacketDistributor.sendToPlayer(player, new CurrentColonyPacket(colony));
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CurrentColony.loggedIn(player);
        }
    }

    // A respawned player is a new entity, whose client has not been told yet.
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CurrentColony.refresh(player);
        }
    }
}

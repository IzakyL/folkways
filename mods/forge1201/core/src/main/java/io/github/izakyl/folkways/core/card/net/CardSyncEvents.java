package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class CardSyncEvents {
    private CardSyncEvents() {
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || event.getServer().getTickCount() % CardSync.PERIOD != 0) {
            return;
        }
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            CardSync.due(player).forEach(status -> PacketDistributor.sendToPlayer(player, status));
        }
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        CardSync.forget(event.getEntity());
    }

    // Rows carry item stacks, which have no value equality, so a status is compared as it would travel.
    static byte[] signature(ServerPlayer player, CardStatus status) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            CardStatus.STREAM_CODEC.encode(buffer, status);
            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.readBytes(bytes);
            return bytes;
        } finally {
            buffer.release();
        }
    }
}

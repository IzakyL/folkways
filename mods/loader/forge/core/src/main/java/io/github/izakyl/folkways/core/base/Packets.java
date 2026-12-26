package io.github.izakyl.folkways.core.base;

import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import io.github.izakyl.folkways.core.forge.net.IPayloadContext;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;
import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerPlayer;

public final class Packets {
    private Packets() {
    }

    public static void sendToServer(CustomPacketPayload payload) {
        PacketDistributor.sendToServer(payload);
    }

    public static boolean hasChannel(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return player.connection != null;
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    public static <T extends CustomPacketPayload> BiConsumer<T, IPayloadContext> asPlayer(BiConsumer<T, ServerPlayer> work) {
        return (packet, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                context.enqueueWork(() -> work.accept(packet, player));
            }
        };
    }
}

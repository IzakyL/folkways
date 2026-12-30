package io.github.izakyl.folkways.core.base;

import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

public final class Packets {
    private Packets() {
    }

    public static void sendToServer(PlayPayload payload) {
        ClientPlayNetworking.send(payload);
    }

    public static boolean hasChannel(ServerPlayer player, PlayPayload.Type<?> type) {
        return ServerPlayNetworking.canSend(player, type);
    }

    public static void sendToPlayer(ServerPlayer player, PlayPayload payload) {
        ServerPlayNetworking.send(player, payload);
    }

    public static <T extends PlayPayload> void toServer(PlayPayload.Type<T> type, PacketCodec<FriendlyByteBuf, T> codec,
            BiConsumer<T, ServerPlayer> handler) {
        PayloadTypeRegistry.playC2S().register(type, codec);
        if (!ServerPlayNetworking.registerGlobalReceiver(type, (packet, context) -> handler.accept(packet, context.player()))) {
            throw new IllegalStateException("Duplicate server handler for " + type.id());
        }
    }

    public static <T extends PlayPayload> void toClient(PlayPayload.Type<T> type, PacketCodec<FriendlyByteBuf, T> codec,
            Consumer<T> handler) {
        PayloadTypeRegistry.playS2C().register(type, codec);
        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) {
            Client.register(type, handler);
        }
    }

    private static final class Client {
        static <T extends PlayPayload> void register(PlayPayload.Type<T> type, Consumer<T> handler) {
            if (!ClientPlayNetworking.registerGlobalReceiver(type, (packet, context) -> handler.accept(packet))) {
                throw new IllegalStateException("Duplicate client handler for " + type.id());
            }
        }
    }
}

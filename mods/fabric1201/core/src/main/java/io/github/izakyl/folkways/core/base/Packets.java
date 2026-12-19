package io.github.izakyl.folkways.core.base;

import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

public final class Packets {
    private Packets() {
    }

    // Fabric's typed 1.20.1 receivers dispatch on the game thread. Keep their packet wrappers
    // out of the common payloads so Forge can use the same types and field codecs.
    private record Packet<T extends PlayPayload>(Binding<T> binding, T value) implements FabricPacket {
        @Override
        public PacketType<?> getType() {
            return binding.type;
        }

        @Override
        public void write(FriendlyByteBuf buffer) {
            binding.codec.encode(buffer, value);
        }
    }

    private static final class Binding<T extends PlayPayload> {
        final PacketCodec<FriendlyByteBuf, T> codec;
        final PacketType<Packet<T>> type;

        Binding(PlayPayload.Type<T> id, PacketCodec<FriendlyByteBuf, T> codec) {
            this.codec = codec;
            this.type = PacketType.create(id.id(), buffer -> new Packet<>(this, codec.decode(buffer)));
        }
    }

    private static final Map<PlayPayload.Type<?>, Binding<?>> SERVERBOUND = new HashMap<>();
    private static final Map<PlayPayload.Type<?>, Binding<?>> CLIENTBOUND = new HashMap<>();

    private static <T extends PlayPayload> Packet<T> wrap(Map<PlayPayload.Type<?>, Binding<?>> bindings, T payload) {
        // Each payload declares its own Type<T> and registration binds exactly that type to its codec.
        @SuppressWarnings("unchecked")
        var binding = (Binding<T>) bindings.get(payload.type());
        if (binding == null) {
            throw new IllegalStateException("Unregistered Folkways packet " + payload.type().id());
        }
        return new Packet<>(binding, payload);
    }

    public static void sendToServer(PlayPayload payload) {
        ClientPlayNetworking.send(wrap(SERVERBOUND, payload));
    }

    public static boolean hasChannel(ServerPlayer player, PlayPayload.Type<?> type) {
        return ServerPlayNetworking.canSend(player, type.id());
    }

    public static void sendToPlayer(ServerPlayer player, PlayPayload payload) {
        ServerPlayNetworking.send(player, wrap(CLIENTBOUND, payload));
    }

    public static <T extends PlayPayload> void toServer(PlayPayload.Type<T> type, PacketCodec<FriendlyByteBuf, T> codec,
            BiConsumer<T, ServerPlayer> handler) {
        var binding = new Binding<>(type, codec);
        if (SERVERBOUND.putIfAbsent(type, binding) != null || !ServerPlayNetworking.registerGlobalReceiver(binding.type,
                (packet, player, sender) -> handler.accept(packet.value(), player))) {
            throw new IllegalStateException("Duplicate server handler for " + type.id());
        }
    }

    public static <T extends PlayPayload> void toClient(PlayPayload.Type<T> type, PacketCodec<FriendlyByteBuf, T> codec,
            Consumer<T> handler) {
        var binding = new Binding<>(type, codec);
        if (CLIENTBOUND.putIfAbsent(type, binding) != null) {
            throw new IllegalStateException("Duplicate client codec for " + type.id());
        }
        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) {
            Client.register(binding.type, handler);
        }
    }

    private static final class Client {
        static <T extends PlayPayload> void register(PacketType<Packet<T>> type, Consumer<T> handler) {
            if (!ClientPlayNetworking.registerGlobalReceiver(type, (packet, player, sender) -> handler.accept(packet.value()))) {
                throw new IllegalStateException("Duplicate client handler for " + type.getId());
            }
        }
    }
}

package io.github.izakyl.folkways.core.base.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.Packets;
import io.netty.handler.codec.DecoderException;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

public final class PlayChannel {
    private final String version;

    private PlayChannel(String version) {
        this.version = version;
    }

    public static void listen(Consumer<PlayChannel> register) {
        listen(() -> FolkwaysCoreMod.NETWORK_VERSION, register);
    }

    public static void listen(Supplier<String> version, Consumer<PlayChannel> register) {
        register.accept(new PlayChannel(version.get()));
    }

    public <T extends PlayPayload> void toServer(PlayPayload.Type<T> type, PacketCodec<FriendlyByteBuf, T> codec,
            BiConsumer<T, ServerPlayer> handler) {
        Packets.toServer(type, versioned(codec), handler);
    }

    public <T extends PlayPayload> void toClient(PlayPayload.Type<T> type, PacketCodec<FriendlyByteBuf, T> codec,
            Consumer<T> handler) {
        Packets.toClient(type, versioned(codec), handler);
    }

    public <T extends PlayPayload> void bidirectional(PlayPayload.Type<T> type, PacketCodec<FriendlyByteBuf, T> codec,
            BiFunction<T, ServerPlayer, T> server, Consumer<T> client) {
        toServer(type, codec, (packet, player) -> Packets.sendToPlayer(player, server.apply(packet, player)));
        toClient(type, codec, client);
    }

    // Fabric negotiates channel IDs but not the protocol versions of individual modules.
    private <T> PacketCodec<FriendlyByteBuf, T> versioned(PacketCodec<FriendlyByteBuf, T> codec) {
        return PacketCodec.of((buffer, packet) -> {
            buffer.writeUtf(version);
            codec.encode(buffer, packet);
        }, buffer -> {
            if (!version.equals(buffer.readUtf())) {
                throw new DecoderException("Incompatible Folkways protocol, expected " + version);
            }
            return codec.decode(buffer);
        });
    }
}

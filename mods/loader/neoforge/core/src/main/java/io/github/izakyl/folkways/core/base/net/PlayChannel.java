package io.github.izakyl.folkways.core.base.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.ModBootstrap;
import io.github.izakyl.folkways.core.base.Packets;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Play handlers run on the game thread, with the sending player resolved by the loader. */
public final class PlayChannel {
    private final PayloadRegistrar registrar;

    private PlayChannel(PayloadRegistrar registrar) {
        this.registrar = registrar;
    }

    public static void listen(IEventBus bus, Consumer<PlayChannel> register) {
        listen(bus, () -> FolkwaysCoreMod.NETWORK_VERSION, register);
    }

    public static void listen(IEventBus bus, Supplier<String> version, Consumer<PlayChannel> register) {
        bus.addListener((RegisterPayloadHandlersEvent event) ->
            register.accept(new PlayChannel(event.registrar(version.get()))));
    }

    public <T extends PlayPayload> void toServer(PlayPayload.Type<T> type, PacketCodec<FriendlyByteBuf, T> codec,
            BiConsumer<T, ServerPlayer> handler) {
        registrar.playToServer(type, codec, Packets.asPlayer(handler));
    }

    public <T extends PlayPayload> void toClient(PlayPayload.Type<T> type, PacketCodec<FriendlyByteBuf, T> codec,
            Consumer<T> handler) {
        registrar.playToClient(type, codec, (packet, context) -> {
            if (ModBootstrap.client()) {
                context.enqueueWork(() -> handler.accept(packet));
            }
        });
    }

    /** Use the same payload in both directions and reply on the requesting connection. */
    public <T extends PlayPayload> void bidirectional(PlayPayload.Type<T> type, PacketCodec<FriendlyByteBuf, T> codec,
            BiFunction<T, ServerPlayer, T> server, Consumer<T> client) {
        IPayloadHandler<T> handler = (packet, context) -> context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                context.reply(server.apply(packet, player));
            } else {
                client.accept(packet);
            }
        });
        registrar.playBidirectional(type, codec, handler);
    }
}

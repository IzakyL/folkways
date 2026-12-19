package io.github.izakyl.folkways.core.base.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.Packets;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Play handlers run on the game thread, with the sending player resolved by the loader. */
public final class PlayChannel {
    private final PayloadRegistrar registrar;

    private PlayChannel(RegisterPayloadHandlersEvent event) {
        registrar = event.registrar(FolkwaysCoreMod.NETWORK_VERSION);
    }

    public static void listen(IEventBus bus, Consumer<PlayChannel> register) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> register.accept(new PlayChannel(event)));
    }

    public <T extends PlayPayload> void toServer(PlayPayload.Type<T> type, PacketCodec<FriendlyByteBuf, T> codec,
            BiConsumer<T, ServerPlayer> handler) {
        registrar.playToServer(type, codec, Packets.asPlayer(handler));
    }

    public <T extends PlayPayload> void toClient(PlayPayload.Type<T> type, PacketCodec<FriendlyByteBuf, T> codec,
            Consumer<T> handler) {
        registrar.playToClient(type, codec, (packet, context) -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                context.enqueueWork(() -> handler.accept(packet));
            }
        });
    }
}

package io.github.izakyl.folkways.core.fabric;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

record BookSync(List<Component> pages) implements CustomPacketPayload {
    private static final Type<BookSync> TYPE = new Type<>(PlatformIds.of("folkways_core", "colony_book"));
    static final StreamCodec<RegistryFriendlyByteBuf, BookSync> CODEC =
        ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(100)).map(BookSync::new, BookSync::pages);

    BookSync {
        if (pages.isEmpty() || pages.size() > 100) {
            throw new IllegalArgumentException("Invalid colony book page count " + pages.size());
        }
        pages = List.copyOf(pages);
    }

    @Override
    public Type<BookSync> type() {
        return TYPE;
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(TYPE, CODEC);
    }

    static void send(ServerPlayer player, List<Component> pages) {
        if (ServerPlayNetworking.canSend(player, TYPE)) {
            ServerPlayNetworking.send(player, new BookSync(pages));
        }
    }

    static void registerClient() {
        Client.register();
    }

    // Dedicated servers verify the payload class without linking any screen types.
    private static final class Client {
        static void register() {
            ClientPlayNetworking.registerGlobalReceiver(TYPE, (packet, context) ->
                context.client().setScreen(new BookViewScreen(new BookViewScreen.BookAccess(packet.pages()))));
        }
    }
}

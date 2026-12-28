package io.github.izakyl.folkways.core.forge.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.net.PayloadFragment;
import io.netty.buffer.Unpooled;
import io.netty.util.AttributeKey;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModLoader;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** A separate packet ID and codec table per direction. Only registered play payloads can be dispatched. */
public final class ForgePayloads {
    private static final AttributeKey<PayloadFragment.Assembly> ASSEMBLY =
        AttributeKey.valueOf(FolkwaysCoreMod.ID + ":assembly");
    static final RegisterPayloadHandlersEvent HANDLERS = new RegisterPayloadHandlersEvent();
    static SimpleChannel channel;

    record Serverbound(PayloadFragment fragment) {}
    record Clientbound(PayloadFragment fragment) {}

    private ForgePayloads() {
    }

    public static void register() {
        ModLoader.get().postEventWrapContainerInModOrder(HANDLERS);
        String versions = HANDLERS.serverbound.versions() + "/" + HANDLERS.clientbound.versions();
        String protocol = UUID.nameUUIDFromBytes(versions.getBytes(StandardCharsets.UTF_8)).toString();
        channel = NetworkRegistry.newSimpleChannel(new ResourceLocation(FolkwaysCoreMod.ID, "play"),
            () -> protocol, protocol::equals, protocol::equals);
        channel.messageBuilder(Serverbound.class, 0, NetworkDirection.PLAY_TO_SERVER)
            .encoder((message, buffer) -> message.fragment().write(buffer))
            .decoder(buffer -> new Serverbound(PayloadFragment.read(buffer)))
            .consumerNetworkThread((message, context) -> {
                receive(HANDLERS.serverbound, message.fragment(), context.get());
            }).add();
        channel.messageBuilder(Clientbound.class, 1, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((message, buffer) -> message.fragment().write(buffer))
            .decoder(buffer -> new Clientbound(PayloadFragment.read(buffer)))
            .consumerNetworkThread((message, context) -> {
                receive(HANDLERS.clientbound, message.fragment(), context.get());
            }).add();
    }

    static void send(PayloadRegistrar.Registry registry, CustomPacketPayload packet, Consumer<PayloadFragment> sender) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer(256, PayloadFragment.MAX_BYTES));
        try {
            registry.write(buffer, packet);
            // Ordered fragments from another producer must not interrupt this payload.
            synchronized (registry) {
                PayloadFragment.split(buffer, sender);
            }
        } finally {
            buffer.release();
        }
    }

    private static void receive(PayloadRegistrar.Registry registry, PayloadFragment part, NetworkEvent.Context context) {
        var attribute = context.attr(ASSEMBLY);
        if (attribute.get() == null) {
            attribute.set(new PayloadFragment.Assembly());
        }
        byte[] bytes = attribute.get().accept(part);
        if (bytes == null) {
            context.setPacketHandled(true);
            return;
        }
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
        try {
            registry.handle(registry.read(buffer), context);
        } finally {
            buffer.release();
        }
    }
}

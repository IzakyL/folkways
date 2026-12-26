package io.github.izakyl.folkways.core.forge.net;

import io.github.izakyl.folkways.core.base.net.PlayCodec;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

public final class PayloadRegistrar {
    private final Registry serverbound;
    private final Registry clientbound;
    private final String version;

    PayloadRegistrar(Registry serverbound, Registry clientbound, String version) {
        this.serverbound = serverbound;
        this.clientbound = clientbound;
        this.version = version;
    }

    public <T extends CustomPacketPayload> PayloadRegistrar playToServer(CustomPacketPayload.Type<T> type,
            PlayCodec<? super FriendlyByteBuf, T> codec, BiConsumer<T, IPayloadContext> handler) {
        serverbound.register(type, version, codec, handler);
        return this;
    }

    public <T extends CustomPacketPayload> PayloadRegistrar playToClient(CustomPacketPayload.Type<T> type,
            PlayCodec<? super FriendlyByteBuf, T> codec, BiConsumer<T, IPayloadContext> handler) {
        clientbound.register(type, version, codec, handler);
        return this;
    }

    public <T extends CustomPacketPayload> PayloadRegistrar playBidirectional(CustomPacketPayload.Type<T> type,
            PlayCodec<? super FriendlyByteBuf, T> codec, BiConsumer<T, IPayloadContext> handler) {
        return playToClient(type, codec, handler).playToServer(type, codec, handler);
    }

    private record Entry<T extends CustomPacketPayload>(String version,
            PlayCodec<? super FriendlyByteBuf, T> codec, BiConsumer<T, IPayloadContext> handler) {}

    static final class Registry {
        private final Map<ResourceLocation, Entry<?>> entries = new HashMap<>();

        <T extends CustomPacketPayload> void register(CustomPacketPayload.Type<T> type, String version,
                PlayCodec<? super FriendlyByteBuf, T> codec, BiConsumer<T, IPayloadContext> handler) {
            if (entries.putIfAbsent(type.id(), new Entry<>(version, codec, handler)) != null) {
                throw new IllegalArgumentException("Duplicate payload " + type.id());
            }
        }

        String versions() {
            Map<ResourceLocation, String> versions = new TreeMap<>();
            entries.forEach((id, entry) -> versions.put(id, entry.version()));
            return versions.toString();
        }

        @SuppressWarnings("unchecked")
        private <T extends CustomPacketPayload> Entry<T> lookup(ResourceLocation id) {
            Entry<?> entry = entries.get(id);
            if (entry == null) {
                throw new IllegalArgumentException("Unknown payload " + id);
            }
            return (Entry<T>) entry;
        }

        void write(FriendlyByteBuf buffer, CustomPacketPayload packet) {
            ResourceLocation id = packet.type().id();
            buffer.writeResourceLocation(id);
            lookup(id).codec().encode(buffer, packet);
        }

        CustomPacketPayload read(FriendlyByteBuf buffer) {
            ResourceLocation id = buffer.readResourceLocation();
            CustomPacketPayload packet = lookup(id).codec().decode(buffer);
            if (!id.equals(packet.type().id()) || buffer.isReadable()) {
                throw new IllegalArgumentException("Malformed payload " + id);
            }
            return packet;
        }

        void handle(CustomPacketPayload packet, NetworkEvent.Context context) {
            lookup(packet.type().id()).handler().accept(packet, new IPayloadContext(context));
            context.setPacketHandled(true);
        }
    }
}

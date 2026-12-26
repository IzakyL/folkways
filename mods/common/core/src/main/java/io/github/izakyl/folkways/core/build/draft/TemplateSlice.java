package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Keep clientbound custom payloads below 1 MiB. Transfer one template at a time in smaller slices. */
record TemplateSlice(int index, int count, int offset, boolean lastSlice, byte[] bytes) implements PlayPayload {
    static final Type<TemplateSlice> TYPE = new Type<>(PlatformIds.of("folkways_core", "piece_slice"));
    static final PacketCodec<FriendlyByteBuf, TemplateSlice> STREAM_CODEC =
        PacketCodec.ofMember(TemplateSlice::encode, TemplateSlice::decode);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    static final int MOST_PIECES = 256;
    static final int MOST_BYTES = 8 << 20;
    private static final int SLICE = 512 << 10;

    static void send(Map<ResourceLocation, CompoundTag> files, Consumer<TemplateSlice> sender) {
        int count = Math.min(files.size(), MOST_PIECES);
        if (count == 0) {
            sender.accept(new TemplateSlice(0, 0, 0, true, new byte[0]));
            return;
        }
        int index = 0;
        for (var entry : files.entrySet()) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                buffer.writeResourceLocation(entry.getKey());
                buffer.writeNbt(entry.getValue());
                while (buffer.isReadable()) {
                    int offset = buffer.readerIndex();
                    byte[] bytes = new byte[Math.min(SLICE, buffer.readableBytes())];
                    buffer.readBytes(bytes);
                    sender.accept(new TemplateSlice(index, count, offset, !buffer.isReadable(), bytes));
                }
            } finally {
                buffer.release();
            }
            if (++index == count) {
                break;
            }
        }
    }

    void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(index);
        buffer.writeVarInt(count);
        buffer.writeVarInt(offset);
        buffer.writeBoolean(lastSlice);
        buffer.writeByteArray(bytes);
    }

    static TemplateSlice decode(FriendlyByteBuf buffer) {
        return new TemplateSlice(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
            buffer.readBoolean(), buffer.readByteArray(SLICE));
    }

    // One receiver per connection. A partial transfer is never visible to the pattern library.
    static final class Receiver {
        private final Map<ResourceLocation, CompoundTag> files = new LinkedHashMap<>();
        private ByteArrayOutputStream pending;
        private int count;

        Optional<Map<ResourceLocation, CompoundTag>> accept(TemplateSlice slice) {
            if (slice.index == 0 && slice.offset == 0) {
                files.clear();
                pending = null;
                count = slice.count;
                if (count == 0) {
                    return Optional.of(Map.of());
                }
            }
            if (slice.count != count || count < 1 || count > MOST_PIECES || slice.index != files.size()
                    || slice.index >= count || slice.offset != (pending == null ? 0 : pending.size())
                    || slice.bytes.length == 0 || slice.offset + slice.bytes.length > MOST_BYTES + 65536) {
                throw new DecoderException("Invalid template library slice");
            }
            if (!slice.lastSlice || pending != null) {
                if (pending == null) {
                    pending = new ByteArrayOutputStream();
                }
                pending.writeBytes(slice.bytes);
                if (!slice.lastSlice) {
                    return Optional.empty();
                }
            }
            byte[] data = pending == null ? slice.bytes : pending.toByteArray();
            pending = null;
            var buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
            try {
                var id = buffer.readResourceLocation();
                CompoundTag tag = NativeFields.readTag(buffer, MOST_BYTES);
                if (tag == null || buffer.isReadable() || files.putIfAbsent(id, tag) != null) {
                    throw new DecoderException("Invalid template library entry");
                }
            } finally {
                buffer.release();
            }
            if (files.size() < count) {
                return Optional.empty();
            }
            Map<ResourceLocation, CompoundTag> complete = Map.copyOf(files);
            files.clear();
            count = 0;
            return Optional.of(complete);
        }
    }
}

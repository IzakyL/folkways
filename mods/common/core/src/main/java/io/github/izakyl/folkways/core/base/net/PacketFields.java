package io.github.izakyl.folkways.core.base.net;

import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public final class PacketFields {
    public static final PacketCodec<FriendlyByteBuf, Boolean> BOOL =
        PacketCodec.of(FriendlyByteBuf::writeBoolean, FriendlyByteBuf::readBoolean);
    public static final PacketCodec<FriendlyByteBuf, Integer> VAR_INT =
        PacketCodec.of(FriendlyByteBuf::writeVarInt, FriendlyByteBuf::readVarInt);
    public static final PacketCodec<FriendlyByteBuf, Float> FLOAT =
        PacketCodec.of(FriendlyByteBuf::writeFloat, FriendlyByteBuf::readFloat);
    public static final PacketCodec<FriendlyByteBuf, Double> DOUBLE =
        PacketCodec.of(FriendlyByteBuf::writeDouble, FriendlyByteBuf::readDouble);
    public static final PacketCodec<FriendlyByteBuf, UUID> UUID_CODEC =
        PacketCodec.of((b, id) -> b.writeUUID(id), b -> b.readUUID());
    public static final PacketCodec<FriendlyByteBuf, BlockPos> BLOCK_POS =
        PacketCodec.of((b, pos) -> b.writeBlockPos(pos), b -> b.readBlockPos());
    public static final PacketCodec<FriendlyByteBuf, ResourceLocation> RESOURCE_LOCATION =
        PacketCodec.of(FriendlyByteBuf::writeResourceLocation, FriendlyByteBuf::readResourceLocation);

    private PacketFields() {
    }

    public static Vec3 readVector(FriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    public static void writeVector(FriendlyByteBuf buffer, Vec3 vector) {
        buffer.writeDouble(vector.x);
        buffer.writeDouble(vector.y);
        buffer.writeDouble(vector.z);
    }

    public static PacketCodec<FriendlyByteBuf, String> stringUtf8(int limit) {
        return PacketCodec.of((buffer, value) -> buffer.writeUtf(value, limit), buffer -> buffer.readUtf(limit));
    }

    // Match the native VarInt-prefixed wire format on versions without a bounded array reader.
    public static PacketCodec<FriendlyByteBuf, long[]> longArray(int limit) {
        return PacketCodec.of((buffer, values) -> {
            if (values.length > limit) {
                throw new EncoderException("Long array exceeds " + limit + " entries");
            }
            buffer.writeLongArray(values);
        }, buffer -> {
            int size = buffer.readVarInt();
            if (size < 0 || size > limit || size > buffer.readableBytes() / Long.BYTES) {
                throw new DecoderException("Invalid long array size " + size);
            }
            long[] values = new long[size];
            for (int i = 0; i < size; i++) {
                values[i] = buffer.readLong();
            }
            return values;
        });
    }

    public static <T> PacketCodec<FriendlyByteBuf, T> idMapper(IntFunction<T> read, ToIntFunction<T> write) {
        return VAR_INT.map(read::apply, write::applyAsInt);
    }

    public static <T> PacketCodec<FriendlyByteBuf, Optional<T>> optional(PacketCodec<FriendlyByteBuf, T> entry) {
        return PacketCodec.of((buffer, value) -> {
            buffer.writeBoolean(value.isPresent());
            value.ifPresent(item -> entry.encode(buffer, item));
        }, buffer -> buffer.readBoolean() ? Optional.of(entry.decode(buffer)) : Optional.empty());
    }

    public static <T> Function<PacketCodec<FriendlyByteBuf, T>, PacketCodec<FriendlyByteBuf, List<T>>> list() {
        return list(Integer.MAX_VALUE);
    }

    public static <T> Function<PacketCodec<FriendlyByteBuf, T>, PacketCodec<FriendlyByteBuf, List<T>>> list(int limit) {
        return entry -> PacketCodec.of((buffer, items) -> {
            if (items.size() > limit) {
                throw new EncoderException("List exceeds " + limit + " entries");
            }
            buffer.writeVarInt(items.size());
            items.forEach(item -> entry.encode(buffer, item));
        }, buffer -> {
            int size = buffer.readVarInt();
            if (size < 0 || size > limit) {
                throw new DecoderException("Invalid list size " + size);
            }
            List<T> items = new ArrayList<>(Math.min(size, 1024));
            for (int i = 0; i < size; i++) {
                items.add(entry.decode(buffer));
            }
            return List.copyOf(items);
        });
    }
}

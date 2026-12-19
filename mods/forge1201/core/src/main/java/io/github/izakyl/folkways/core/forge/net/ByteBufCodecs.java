package io.github.izakyl.folkways.core.forge.net;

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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public final class ByteBufCodecs {
    public static final StreamCodec<FriendlyByteBuf, Boolean> BOOL =
        StreamCodec.of(FriendlyByteBuf::writeBoolean, FriendlyByteBuf::readBoolean);
    public static final StreamCodec<FriendlyByteBuf, Integer> VAR_INT =
        StreamCodec.of(FriendlyByteBuf::writeVarInt, FriendlyByteBuf::readVarInt);
    public static final StreamCodec<FriendlyByteBuf, Float> FLOAT =
        StreamCodec.of(FriendlyByteBuf::writeFloat, FriendlyByteBuf::readFloat);
    public static final StreamCodec<FriendlyByteBuf, Double> DOUBLE =
        StreamCodec.of(FriendlyByteBuf::writeDouble, FriendlyByteBuf::readDouble);
    public static final StreamCodec<FriendlyByteBuf, CompoundTag> COMPOUND_TAG =
        StreamCodec.of(FriendlyByteBuf::writeNbt, buffer -> {
            CompoundTag tag = buffer.readNbt();
            if (tag == null) {
                throw new DecoderException("Expected a compound tag");
            }
            return tag;
        });
    public static final StreamCodec<FriendlyByteBuf, UUID> UUID_CODEC =
        StreamCodec.of(FriendlyByteBuf::writeUUID, FriendlyByteBuf::readUUID);
    public static final StreamCodec<FriendlyByteBuf, BlockPos> BLOCK_POS =
        StreamCodec.of(FriendlyByteBuf::writeBlockPos, FriendlyByteBuf::readBlockPos);
    public static final StreamCodec<FriendlyByteBuf, ResourceLocation> RESOURCE_LOCATION =
        StreamCodec.of(FriendlyByteBuf::writeResourceLocation, FriendlyByteBuf::readResourceLocation);
    public static final StreamCodec<FriendlyByteBuf, Component> COMPONENT =
        StreamCodec.of(FriendlyByteBuf::writeComponent, FriendlyByteBuf::readComponent);

    private ByteBufCodecs() {
    }

    public static Vec3 readVector(FriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    public static void writeVector(FriendlyByteBuf buffer, Vec3 vector) {
        buffer.writeDouble(vector.x);
        buffer.writeDouble(vector.y);
        buffer.writeDouble(vector.z);
    }

    public static StreamCodec<FriendlyByteBuf, String> stringUtf8(int limit) {
        return StreamCodec.of((buffer, value) -> buffer.writeUtf(value, limit), buffer -> buffer.readUtf(limit));
    }

    public static <T> StreamCodec<FriendlyByteBuf, T> idMapper(IntFunction<T> read, ToIntFunction<T> write) {
        return VAR_INT.map(read::apply, write::applyAsInt);
    }

    public static <T> StreamCodec<FriendlyByteBuf, Optional<T>> optional(StreamCodec<FriendlyByteBuf, T> entry) {
        return StreamCodec.of((buffer, value) -> {
            buffer.writeBoolean(value.isPresent());
            value.ifPresent(item -> entry.encode(buffer, item));
        }, buffer -> buffer.readBoolean() ? Optional.of(entry.decode(buffer)) : Optional.empty());
    }

    public static <T> Function<StreamCodec<FriendlyByteBuf, T>, StreamCodec<FriendlyByteBuf, List<T>>> list() {
        return list(Integer.MAX_VALUE);
    }

    public static <T> Function<StreamCodec<FriendlyByteBuf, T>, StreamCodec<FriendlyByteBuf, List<T>>> list(int limit) {
        return entry -> StreamCodec.of((buffer, items) -> {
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

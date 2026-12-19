package io.github.izakyl.folkways.core.base.net;

import io.netty.buffer.ByteBuf;
import com.mojang.serialization.Codec;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

public final class NativeFields {
    private NativeFields() {
    }

    public static final PacketCodec<FriendlyByteBuf, Component> COMPONENT =
        PacketCodec.of(FriendlyByteBuf::writeComponent, FriendlyByteBuf::readComponent);
    public static final PacketCodec<FriendlyByteBuf, Component> TRUSTED_COMPONENT = COMPONENT;
    public static final PacketCodec<FriendlyByteBuf, GlobalPos> GLOBAL_POS =
        PacketCodec.of(FriendlyByteBuf::writeGlobalPos, FriendlyByteBuf::readGlobalPos);
    public static final PacketCodec<FriendlyByteBuf, CompoundTag> COMPOUND_TAG =
        PacketCodec.of(FriendlyByteBuf::writeNbt, buffer -> {
            CompoundTag tag = buffer.readNbt();
            if (tag == null) {
                throw new DecoderException("Expected a compound tag");
            }
            return tag;
        });

    public static <T> PacketCodec<FriendlyByteBuf, T> fromCodec(Codec<T> format) {
        return PacketCodec.of((buf, value) -> buf.writeJsonWithCodec(format, value),
            buf -> buf.readJsonWithCodec(format));
    }

    public static FriendlyByteBuf buffer(RegistryAccess registries) {
        return buffer(registries, Unpooled.buffer());
    }

    public static FriendlyByteBuf buffer(RegistryAccess registries, ByteBuf data) {
        return new FriendlyByteBuf(data);
    }

    public static RegistryAccess registries(FriendlyByteBuf buffer) {
        return RegistryAccess.EMPTY;
    }

    public static CompoundTag readTag(FriendlyByteBuf buffer, long limit) {
        return buffer.readNbt(new NbtAccounter(limit));
    }
}

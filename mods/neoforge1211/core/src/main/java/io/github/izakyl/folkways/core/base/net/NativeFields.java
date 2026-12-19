package io.github.izakyl.folkways.core.base.net;

import io.netty.buffer.ByteBuf;
import com.mojang.serialization.Codec;
import io.netty.buffer.Unpooled;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public final class NativeFields {
    private NativeFields() {
    }

    public static final PacketCodec<FriendlyByteBuf, Component> COMPONENT =
        text(ComponentSerialization.STREAM_CODEC);
    public static final PacketCodec<FriendlyByteBuf, Component> TRUSTED_COMPONENT =
        text(ComponentSerialization.TRUSTED_STREAM_CODEC);
    public static final PacketCodec<FriendlyByteBuf, GlobalPos> GLOBAL_POS =
        PacketCodec.of(GlobalPos.STREAM_CODEC::encode, GlobalPos.STREAM_CODEC::decode);
    public static final PacketCodec<FriendlyByteBuf, CompoundTag> COMPOUND_TAG =
        PacketCodec.of(ByteBufCodecs.COMPOUND_TAG::encode, ByteBufCodecs.COMPOUND_TAG::decode);

    private static PacketCodec<FriendlyByteBuf, Component> text(StreamCodec<RegistryFriendlyByteBuf, Component> codec) {
        return PacketCodec.of((buffer, value) -> codec.encode((RegistryFriendlyByteBuf) buffer, value),
            buffer -> codec.decode((RegistryFriendlyByteBuf) buffer));
    }

    public static <T> PacketCodec<FriendlyByteBuf, T> fromCodec(Codec<T> format) {
        var codec = ByteBufCodecs.fromCodec(format);
        return PacketCodec.of(codec::encode, codec::decode);
    }

    public static FriendlyByteBuf buffer(RegistryAccess registries) {
        return buffer(registries, Unpooled.buffer());
    }

    public static FriendlyByteBuf buffer(RegistryAccess registries, ByteBuf data) {
        return new RegistryFriendlyByteBuf(data, registries);
    }

    public static RegistryAccess registries(FriendlyByteBuf buffer) {
        return ((RegistryFriendlyByteBuf) buffer).registryAccess();
    }

    public static CompoundTag readTag(FriendlyByteBuf buffer, long limit) {
        return (CompoundTag) buffer.readNbt(NbtAccounter.create(limit));
    }
}

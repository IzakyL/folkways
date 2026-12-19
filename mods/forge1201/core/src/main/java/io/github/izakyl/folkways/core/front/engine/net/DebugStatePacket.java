package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import io.github.izakyl.folkways.core.forge.net.ByteBufCodecs;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record DebugStatePacket(Optional<UUID> colony) implements CustomPacketPayload {
    public static final Type<DebugStatePacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "debug_state"));
    public static final StreamCodec<FriendlyByteBuf, DebugStatePacket> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.optional(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC), DebugStatePacket::colony,
        DebugStatePacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

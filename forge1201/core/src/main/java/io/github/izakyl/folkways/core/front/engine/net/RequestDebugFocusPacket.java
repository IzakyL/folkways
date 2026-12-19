package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RequestDebugFocusPacket(UUID colony, DebugTarget target) implements CustomPacketPayload {
    public static final Type<RequestDebugFocusPacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "request_debug_focus"));
    public static final StreamCodec<FriendlyByteBuf, RequestDebugFocusPacket> STREAM_CODEC =
        StreamCodec.composite(
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC, RequestDebugFocusPacket::colony,
        DebugTarget.STREAM_CODEC, RequestDebugFocusPacket::target,
        RequestDebugFocusPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

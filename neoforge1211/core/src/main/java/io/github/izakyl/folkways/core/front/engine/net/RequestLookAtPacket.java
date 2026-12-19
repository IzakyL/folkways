package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.UUID;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * What the player looks at, and for a field, where its samples are wanted: around the focus, as far as the reach (in
 * blocks) the view from above takes in. The server bounds both.
 */
public record RequestLookAtPacket(UUID colonyId, Optional<BlockPos> cell, int field, Optional<BlockPos> focus,
        int reach) implements CustomPacketPayload {
    public static final Type<RequestLookAtPacket> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "request_look_at")
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, RequestLookAtPacket> STREAM_CODEC = StreamCodec.composite(
        UUIDUtil.STREAM_CODEC, RequestLookAtPacket::colonyId,
        ByteBufCodecs.optional(BlockPos.STREAM_CODEC), RequestLookAtPacket::cell,
        ByteBufCodecs.VAR_INT, RequestLookAtPacket::field,
        ByteBufCodecs.optional(BlockPos.STREAM_CODEC), RequestLookAtPacket::focus,
        ByteBufCodecs.VAR_INT, RequestLookAtPacket::reach,
        RequestLookAtPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

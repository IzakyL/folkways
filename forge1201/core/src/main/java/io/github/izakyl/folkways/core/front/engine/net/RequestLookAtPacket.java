package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.UUID;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import io.github.izakyl.folkways.core.forge.net.ByteBufCodecs;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * What the player looks at, and for a field, where its samples are wanted: around the focus, as far as the reach (in
 * blocks) the view from above takes in. The server bounds both.
 */
public record RequestLookAtPacket(UUID colonyId, Optional<BlockPos> cell, int field, Optional<BlockPos> focus,
        int reach) implements CustomPacketPayload {
    public static final Type<RequestLookAtPacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "request_look_at")
    );
    public static final StreamCodec<FriendlyByteBuf, RequestLookAtPacket> STREAM_CODEC = StreamCodec.composite(
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC, RequestLookAtPacket::colonyId,
        ByteBufCodecs.optional(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS), RequestLookAtPacket::cell,
        ByteBufCodecs.VAR_INT, RequestLookAtPacket::field,
        ByteBufCodecs.optional(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS), RequestLookAtPacket::focus,
        ByteBufCodecs.VAR_INT, RequestLookAtPacket::reach,
        RequestLookAtPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

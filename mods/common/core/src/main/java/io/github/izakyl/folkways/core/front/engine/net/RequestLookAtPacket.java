package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/**
 * What the player looks at, and for a field, where its samples are wanted: around the focus, as far as the reach (in
 * blocks) the view from above takes in. The server bounds both.
 */
public record RequestLookAtPacket(UUID colonyId, Optional<BlockPos> cell, int field, Optional<BlockPos> focus,
        int reach) implements PlayPayload {
    public static final Type<RequestLookAtPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "request_look_at")
    );
    public static final PacketCodec<FriendlyByteBuf, RequestLookAtPacket> STREAM_CODEC = PacketCodec.composite(
        PacketFields.UUID_CODEC, RequestLookAtPacket::colonyId,
        PacketFields.optional(PacketFields.BLOCK_POS), RequestLookAtPacket::cell,
        PacketFields.VAR_INT, RequestLookAtPacket::field,
        PacketFields.optional(PacketFields.BLOCK_POS), RequestLookAtPacket::focus,
        PacketFields.VAR_INT, RequestLookAtPacket::reach,
        RequestLookAtPacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

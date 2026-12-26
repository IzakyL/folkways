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

/** A pick in the colony from the overhead camera. */
public record PickAtPacket(UUID colonyId, int request, Optional<BlockPos> block, Optional<UUID> holding,
                           Optional<Integer> entity)
    implements PlayPayload {

    public static final Type<PickAtPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "pick_at"));
    public static final PacketCodec<FriendlyByteBuf, PickAtPacket> STREAM_CODEC = PacketCodec.composite(
        PacketFields.UUID_CODEC, PickAtPacket::colonyId,
        PacketFields.VAR_INT, PickAtPacket::request,
        PacketFields.optional(PacketFields.BLOCK_POS), PickAtPacket::block,
        PacketFields.optional(PacketFields.UUID_CODEC), PickAtPacket::holding,
        PacketFields.optional(PacketFields.VAR_INT), PickAtPacket::entity,
        PickAtPacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

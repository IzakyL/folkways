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
 * The bound book used on the world: on the creature or block it was aimed at, and through the zone or path the
 * look passed through. A resident opens on its own window of the book. What else the colony holds there opens on its
 * card, a block before the ground around it; anything else opens the colony's panel.
 */
public record UseBookPacket(UUID colonyId, Optional<Integer> entity, Optional<BlockPos> block, Optional<UUID> holding)
    implements PlayPayload {

    public static final Type<UseBookPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "use_book"));
    public static final PacketCodec<FriendlyByteBuf, UseBookPacket> STREAM_CODEC = PacketCodec.composite(
        PacketFields.UUID_CODEC, UseBookPacket::colonyId,
        PacketFields.optional(PacketFields.VAR_INT), UseBookPacket::entity,
        PacketFields.optional(PacketFields.BLOCK_POS), UseBookPacket::block,
        PacketFields.optional(PacketFields.UUID_CODEC), UseBookPacket::holding,
        UseBookPacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.ByteBufCodecs;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** A pick in the colony from the overhead camera. */
public record PickAtPacket(UUID colonyId, int request, Optional<BlockPos> block, Optional<UUID> holding,
                           Optional<Integer> entity)
    implements CustomPacketPayload {

    public static final Type<PickAtPacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "pick_at"));
    public static final StreamCodec<FriendlyByteBuf, PickAtPacket> STREAM_CODEC = StreamCodec.composite(
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC, PickAtPacket::colonyId,
        ByteBufCodecs.VAR_INT, PickAtPacket::request,
        ByteBufCodecs.optional(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS), PickAtPacket::block,
        ByteBufCodecs.optional(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC), PickAtPacket::holding,
        ByteBufCodecs.optional(ByteBufCodecs.VAR_INT), PickAtPacket::entity,
        PickAtPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

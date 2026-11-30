package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** A pick in the colony from the overhead camera. */
public record PickAtPacket(UUID colonyId, int request, Optional<BlockPos> block, Optional<UUID> holding,
                           Optional<Integer> entity)
    implements CustomPacketPayload {

    public static final Type<PickAtPacket> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "pick_at"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PickAtPacket> STREAM_CODEC = StreamCodec.composite(
        UUIDUtil.STREAM_CODEC, PickAtPacket::colonyId,
        ByteBufCodecs.VAR_INT, PickAtPacket::request,
        ByteBufCodecs.optional(BlockPos.STREAM_CODEC), PickAtPacket::block,
        ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), PickAtPacket::holding,
        ByteBufCodecs.optional(ByteBufCodecs.VAR_INT), PickAtPacket::entity,
        PickAtPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

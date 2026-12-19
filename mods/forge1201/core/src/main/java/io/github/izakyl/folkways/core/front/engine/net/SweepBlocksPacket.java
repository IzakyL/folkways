package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.ByteBufCodecs;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SweepBlocksPacket(UUID colonyId, BlockPos min, BlockPos max, List<ResourceLocation> kinds)
    implements CustomPacketPayload {

    private static final int MOST_KINDS = 64;

    public static final Type<SweepBlocksPacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "ui_sweep_blocks"));
    public static final StreamCodec<FriendlyByteBuf, SweepBlocksPacket> STREAM_CODEC = StreamCodec.composite(
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC, SweepBlocksPacket::colonyId,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS, SweepBlocksPacket::min,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS, SweepBlocksPacket::max,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.RESOURCE_LOCATION.apply(ByteBufCodecs.list(MOST_KINDS)), SweepBlocksPacket::kinds,
        SweepBlocksPacket::new);

    public SweepBlocksPacket {
        kinds = List.copyOf(kinds);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

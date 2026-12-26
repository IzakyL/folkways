package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record SweepBlocksPacket(UUID colonyId, BlockPos min, BlockPos max, List<ResourceLocation> kinds)
    implements PlayPayload {

    private static final int MOST_KINDS = 64;

    public static final Type<SweepBlocksPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "ui_sweep_blocks"));
    public static final PacketCodec<FriendlyByteBuf, SweepBlocksPacket> STREAM_CODEC = PacketCodec.composite(
        PacketFields.UUID_CODEC, SweepBlocksPacket::colonyId,
        PacketFields.BLOCK_POS, SweepBlocksPacket::min,
        PacketFields.BLOCK_POS, SweepBlocksPacket::max,
        PacketFields.RESOURCE_LOCATION.apply(PacketFields.list(MOST_KINDS)), SweepBlocksPacket::kinds,
        SweepBlocksPacket::new);

    public SweepBlocksPacket {
        kinds = List.copyOf(kinds);
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

/** What a zone being handed over would affect, asked to be confirmed: told in words, and where each one stands. */
public record ZoneImpactPacket(CreateZonePacket request, Component affected, List<BlockPos> anchors)
    implements PlayPayload {
    public static final int MOST_ANCHORS = 256;

    public static final Type<ZoneImpactPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "ui_zone_impact"));
    public static final PacketCodec<FriendlyByteBuf, ZoneImpactPacket> STREAM_CODEC = PacketCodec.composite(
        CreateZonePacket.STREAM_CODEC, ZoneImpactPacket::request,
        NativeFields.COMPONENT, ZoneImpactPacket::affected,
        PacketFields.BLOCK_POS.apply(PacketFields.list(MOST_ANCHORS)), ZoneImpactPacket::anchors,
        ZoneImpactPacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

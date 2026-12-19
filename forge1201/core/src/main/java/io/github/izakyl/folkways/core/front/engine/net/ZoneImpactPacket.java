package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

import io.github.izakyl.folkways.core.forge.net.ByteBufCodecs;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** What a zone being handed over would affect, asked to be confirmed: told in words, and where each one stands. */
public record ZoneImpactPacket(CreateZonePacket request, Component affected, List<BlockPos> anchors)
    implements CustomPacketPayload {
    public static final int MOST_ANCHORS = 256;

    public static final Type<ZoneImpactPacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "ui_zone_impact"));
    public static final StreamCodec<FriendlyByteBuf, ZoneImpactPacket> STREAM_CODEC = StreamCodec.composite(
        CreateZonePacket.STREAM_CODEC, ZoneImpactPacket::request,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.COMPONENT, ZoneImpactPacket::affected,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS.apply(ByteBufCodecs.list(MOST_ANCHORS)), ZoneImpactPacket::anchors,
        ZoneImpactPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** What a zone being handed over would affect, asked to be confirmed: told in words, and where each one stands. */
public record ZoneImpactPacket(CreateZonePacket request, Component affected, List<BlockPos> anchors)
    implements CustomPacketPayload {
    public static final int MOST_ANCHORS = 256;

    public static final Type<ZoneImpactPacket> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "ui_zone_impact"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ZoneImpactPacket> STREAM_CODEC = StreamCodec.composite(
        CreateZonePacket.STREAM_CODEC, ZoneImpactPacket::request,
        ComponentSerialization.STREAM_CODEC, ZoneImpactPacket::affected,
        BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(MOST_ANCHORS)), ZoneImpactPacket::anchors,
        ZoneImpactPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

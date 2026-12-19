package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.ByteBufCodecs;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record CreatePathPacket(UUID colonyId, List<BlockPos> points, ResourceLocation delegation,
        CompoundTag settings, BlockPos site)
    implements CustomPacketPayload {

    public static final int MAX_POINTS = 4096;

    public static final Type<CreatePathPacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "ui_create_path"));
    public static final StreamCodec<FriendlyByteBuf, CreatePathPacket> STREAM_CODEC = StreamCodec.composite(
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC, CreatePathPacket::colonyId,
        SyncCodecs.capped(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS, MAX_POINTS), CreatePathPacket::points,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.RESOURCE_LOCATION, CreatePathPacket::delegation,
        ByteBufCodecs.COMPOUND_TAG, CreatePathPacket::settings,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS, CreatePathPacket::site,
        CreatePathPacket::new);

    public CreatePathPacket {
        points = List.copyOf(points);
        settings = settings == null ? new CompoundTag() : settings.copy();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record CreatePathPacket(UUID colonyId, List<BlockPos> points, ResourceLocation delegation,
        CompoundTag settings, BlockPos site)
    implements PlayPayload {

    public static final int MAX_POINTS = 4096;

    public static final Type<CreatePathPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "ui_create_path"));
    public static final PacketCodec<FriendlyByteBuf, CreatePathPacket> STREAM_CODEC = PacketCodec.composite(
        PacketFields.UUID_CODEC, CreatePathPacket::colonyId,
        SyncCodecs.capped(PacketFields.BLOCK_POS, MAX_POINTS), CreatePathPacket::points,
        PacketFields.RESOURCE_LOCATION, CreatePathPacket::delegation,
        NativeFields.COMPOUND_TAG, CreatePathPacket::settings,
        PacketFields.BLOCK_POS, CreatePathPacket::site,
        CreatePathPacket::new);

    public CreatePathPacket {
        points = List.copyOf(points);
        settings = settings == null ? new CompoundTag() : settings.copy();
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

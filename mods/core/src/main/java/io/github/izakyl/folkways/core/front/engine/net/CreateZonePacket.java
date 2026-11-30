package io.github.izakyl.folkways.core.front.engine.net;

import java.util.Optional;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record CreateZonePacket(UUID colonyId, BlockPos min, BlockPos max, ResourceLocation delegation,
        CompoundTag settings, Optional<UUID> confirmation, BlockPos site)
    implements CustomPacketPayload {

    public static final Type<CreateZonePacket> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "ui_create_zone"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CreateZonePacket> STREAM_CODEC =
        StreamCodec.of((buf, packet) -> {
            UUIDUtil.STREAM_CODEC.encode(buf, packet.colonyId());
            BlockPos.STREAM_CODEC.encode(buf, packet.min());
            BlockPos.STREAM_CODEC.encode(buf, packet.max());
            ResourceLocation.STREAM_CODEC.encode(buf, packet.delegation());
            ByteBufCodecs.COMPOUND_TAG.encode(buf, packet.settings());
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).encode(buf, packet.confirmation());
            BlockPos.STREAM_CODEC.encode(buf, packet.site());
        }, buf -> new CreateZonePacket(UUIDUtil.STREAM_CODEC.decode(buf), BlockPos.STREAM_CODEC.decode(buf),
            BlockPos.STREAM_CODEC.decode(buf), ResourceLocation.STREAM_CODEC.decode(buf),
            ByteBufCodecs.COMPOUND_TAG.decode(buf), ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).decode(buf),
            BlockPos.STREAM_CODEC.decode(buf)));

    public CreateZonePacket {
        settings = settings == null ? new CompoundTag() : settings.copy();
    }

    public CreateZonePacket(UUID colonyId, BlockPos min, BlockPos max, ResourceLocation delegation,
            CompoundTag settings) {
        this(colonyId, min, max, delegation, settings, Optional.empty(), max);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

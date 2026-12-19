package io.github.izakyl.folkways.core.front.engine.net;

import java.util.Optional;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.ByteBufCodecs;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record CreateZonePacket(UUID colonyId, BlockPos min, BlockPos max, ResourceLocation delegation,
        CompoundTag settings, Optional<UUID> confirmation, BlockPos site)
    implements CustomPacketPayload {

    public static final Type<CreateZonePacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "ui_create_zone"));
    public static final StreamCodec<FriendlyByteBuf, CreateZonePacket> STREAM_CODEC =
        StreamCodec.of((buf, packet) -> {
            io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC.encode(buf, packet.colonyId());
            io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS.encode(buf, packet.min());
            io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS.encode(buf, packet.max());
            io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.RESOURCE_LOCATION.encode(buf, packet.delegation());
            ByteBufCodecs.COMPOUND_TAG.encode(buf, packet.settings());
            ByteBufCodecs.optional(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC).encode(buf, packet.confirmation());
            io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS.encode(buf, packet.site());
        }, buf -> new CreateZonePacket(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC.decode(buf), io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS.decode(buf),
            io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS.decode(buf), io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.RESOURCE_LOCATION.decode(buf),
            ByteBufCodecs.COMPOUND_TAG.decode(buf), ByteBufCodecs.optional(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC).decode(buf),
            io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS.decode(buf)));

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

package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record CreateZonePacket(UUID colonyId, BlockPos min, BlockPos max, ResourceLocation delegation,
        CompoundTag settings, Optional<UUID> confirmation, BlockPos site)
    implements PlayPayload {

    public static final Type<CreateZonePacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "ui_create_zone"));
    public static final PacketCodec<FriendlyByteBuf, CreateZonePacket> STREAM_CODEC =
        PacketCodec.of((buf, packet) -> {
            PacketFields.UUID_CODEC.encode(buf, packet.colonyId());
            PacketFields.BLOCK_POS.encode(buf, packet.min());
            PacketFields.BLOCK_POS.encode(buf, packet.max());
            PacketFields.RESOURCE_LOCATION.encode(buf, packet.delegation());
            NativeFields.COMPOUND_TAG.encode(buf, packet.settings());
            PacketFields.optional(PacketFields.UUID_CODEC).encode(buf, packet.confirmation());
            PacketFields.BLOCK_POS.encode(buf, packet.site());
        }, buf -> new CreateZonePacket(PacketFields.UUID_CODEC.decode(buf), PacketFields.BLOCK_POS.decode(buf),
            PacketFields.BLOCK_POS.decode(buf), PacketFields.RESOURCE_LOCATION.decode(buf),
            NativeFields.COMPOUND_TAG.decode(buf), PacketFields.optional(PacketFields.UUID_CODEC).decode(buf),
            PacketFields.BLOCK_POS.decode(buf)));

    public CreateZonePacket {
        settings = settings == null ? new CompoundTag() : settings.copy();
    }

    public CreateZonePacket(UUID colonyId, BlockPos min, BlockPos max, ResourceLocation delegation,
            CompoundTag settings) {
        this(colonyId, min, max, delegation, settings, Optional.empty(), max);
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record CommissionPacket(UUID colonyId, ResourceLocation pattern, CompoundTag hint, CompoundTag settings,
        Direction facing, String siteName, boolean raiseInCreative, boolean autoDamageControl)
        implements PlayPayload {

    private static final long MAX_TAG_BYTES = 256 * 1024L;

    public static final Type<CommissionPacket> TYPE = new Type<>(
        PlatformIds.of("folkways_core", "commission"));

    public static final PacketCodec<FriendlyByteBuf, CommissionPacket> STREAM_CODEC =
        PacketCodec.ofMember(CommissionPacket::encode, CommissionPacket::decode);

    public CommissionPacket(UUID colonyId, ResourceLocation pattern, CompoundTag hint,
            CompoundTag settings, Direction facing, String siteName, boolean raiseInCreative) {
        this(colonyId, pattern, hint, settings, facing, siteName, raiseInCreative, true);
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeUUID(colonyId);
        buffer.writeResourceLocation(pattern);
        buffer.writeNbt(hint);
        buffer.writeNbt(settings);
        buffer.writeEnum(facing);
        buffer.writeUtf(SiteNames.typed(siteName), SiteNames.WIRE);
        buffer.writeBoolean(raiseInCreative);
        buffer.writeBoolean(autoDamageControl);
    }

    private static CommissionPacket decode(FriendlyByteBuf buffer) {
        return new CommissionPacket(
            buffer.readUUID(),
            buffer.readResourceLocation(),
            tagOf(buffer),
            tagOf(buffer),
            buffer.readEnum(Direction.class),
            buffer.readUtf(SiteNames.WIRE),
            buffer.readBoolean(), buffer.readBoolean());
    }

    private static CompoundTag tagOf(FriendlyByteBuf buffer) {
        CompoundTag read = NativeFields.readTag(buffer, MAX_TAG_BYTES);
        return read == null ? new CompoundTag() : read;
    }
}

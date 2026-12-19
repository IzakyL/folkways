package io.github.izakyl.folkways.core.build;

import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record CommissionPacket(UUID colonyId, ResourceLocation pattern, CompoundTag hint, CompoundTag settings,
        Direction facing, String siteName, boolean raiseInCreative, boolean autoDamageControl)
        implements CustomPacketPayload {

    private static final long MAX_TAG_BYTES = 256 * 1024L;

    public static final Type<CommissionPacket> TYPE = new Type<>(
        new ResourceLocation("folkways_core", "commission"));

    public static final StreamCodec<FriendlyByteBuf, CommissionPacket> STREAM_CODEC =
        StreamCodec.ofMember(CommissionPacket::encode, CommissionPacket::decode);

    public CommissionPacket(UUID colonyId, ResourceLocation pattern, CompoundTag hint,
            CompoundTag settings, Direction facing, String siteName, boolean raiseInCreative) {
        this(colonyId, pattern, hint, settings, facing, siteName, raiseInCreative, true);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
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
        CompoundTag read = (CompoundTag) buffer.readNbt(new NbtAccounter(MAX_TAG_BYTES));
        return read == null ? new CompoundTag() : read;
    }
}

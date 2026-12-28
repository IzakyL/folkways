package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public record UploadBlueprintPacket(UUID colonyId, String name, String siteName, byte[] file, BlockPos anchor,
        boolean airIsEmpty, Rotation rotation, Mirror mirror, boolean raiseInCreative, boolean autoDamageControl)
        implements PlayPayload {

    public static final int MAX_BYTES = 24 * 1024;

    private static final int MAX_NAME = 64;

    public static final Type<UploadBlueprintPacket> TYPE = new Type<>(
        PlatformIds.of("folkways_core", "upload_blueprint"));

    public static final PacketCodec<FriendlyByteBuf, UploadBlueprintPacket> STREAM_CODEC =
        PacketCodec.ofMember(UploadBlueprintPacket::encode, UploadBlueprintPacket::decode);

    public UploadBlueprintPacket withFile(byte[] other) {
        return new UploadBlueprintPacket(colonyId, name, siteName, other, anchor, airIsEmpty, rotation, mirror,
            raiseInCreative, autoDamageControl);
    }

    public UploadBlueprintPacket(UUID colonyId, String name, String siteName, byte[] file,
            BlockPos anchor, boolean airIsEmpty, Rotation rotation, Mirror mirror, boolean raiseInCreative) {
        this(colonyId, name, siteName, file, anchor, airIsEmpty, rotation, mirror, raiseInCreative, true);
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeUUID(colonyId);
        buffer.writeUtf(name, MAX_NAME);
        buffer.writeUtf(SiteNames.typed(siteName), SiteNames.WIRE);
        buffer.writeByteArray(file);
        buffer.writeBlockPos(anchor);
        buffer.writeBoolean(airIsEmpty);
        buffer.writeEnum(rotation);
        buffer.writeEnum(mirror);
        buffer.writeBoolean(raiseInCreative);
        buffer.writeBoolean(autoDamageControl);
    }

    private static UploadBlueprintPacket decode(FriendlyByteBuf buffer) {
        return new UploadBlueprintPacket(
            buffer.readUUID(),
            buffer.readUtf(MAX_NAME),
            buffer.readUtf(SiteNames.WIRE),
            buffer.readByteArray(MAX_BYTES),
            buffer.readBlockPos(),
            buffer.readBoolean(),
            buffer.readEnum(Rotation.class),
            buffer.readEnum(Mirror.class),
            buffer.readBoolean(), buffer.readBoolean());
    }
}

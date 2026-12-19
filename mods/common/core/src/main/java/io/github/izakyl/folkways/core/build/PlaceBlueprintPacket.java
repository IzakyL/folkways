package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

// A blueprint off the server's own shelf, set down by its name: the server has the file, so none is sent.
public record PlaceBlueprintPacket(UUID colonyId, ResourceLocation blueprint, String siteName, BlockPos anchor,
        boolean airIsEmpty, Rotation rotation, Mirror mirror, boolean raiseInCreative, boolean autoDamageControl)
        implements PlayPayload {

    public static final Type<PlaceBlueprintPacket> TYPE = new Type<>(
        PlatformIds.of("folkways_core", "place_blueprint"));

    public static final PacketCodec<FriendlyByteBuf, PlaceBlueprintPacket> STREAM_CODEC =
        PacketCodec.ofMember(PlaceBlueprintPacket::encode, PlaceBlueprintPacket::decode);

    public PlaceBlueprintPacket(UUID colonyId, ResourceLocation blueprint, String siteName, BlockPos anchor,
            boolean airIsEmpty, Rotation rotation, Mirror mirror, boolean raiseInCreative) {
        this(colonyId, blueprint, siteName, anchor, airIsEmpty, rotation, mirror, raiseInCreative, true);
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }

    private void encode(FriendlyByteBuf buffer) {
        buffer.writeUUID(colonyId);
        buffer.writeResourceLocation(blueprint);
        buffer.writeUtf(SiteNames.typed(siteName), SiteNames.WIRE);
        buffer.writeBlockPos(anchor);
        buffer.writeBoolean(airIsEmpty);
        buffer.writeEnum(rotation);
        buffer.writeEnum(mirror);
        buffer.writeBoolean(raiseInCreative);
        buffer.writeBoolean(autoDamageControl);
    }

    private static PlaceBlueprintPacket decode(FriendlyByteBuf buffer) {
        return new PlaceBlueprintPacket(
            buffer.readUUID(),
            buffer.readResourceLocation(),
            buffer.readUtf(SiteNames.WIRE),
            buffer.readBlockPos(),
            buffer.readBoolean(),
            buffer.readEnum(Rotation.class),
            buffer.readEnum(Mirror.class),
            buffer.readBoolean(), buffer.readBoolean());
    }
}

package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** The rooms the Rooms lens wants: about where the view from above looks, as far as it takes in. The server bounds both. */
public record RequestRoomsPacket(UUID colonyId, BlockPos focus, int reach) implements CustomPacketPayload {
    public static final Type<RequestRoomsPacket> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "request_rooms"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RequestRoomsPacket> STREAM_CODEC = StreamCodec.composite(
        UUIDUtil.STREAM_CODEC, RequestRoomsPacket::colonyId,
        BlockPos.STREAM_CODEC, RequestRoomsPacket::focus,
        ByteBufCodecs.VAR_INT, RequestRoomsPacket::reach,
        RequestRoomsPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

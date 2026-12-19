package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.ByteBufCodecs;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** The rooms the Rooms lens wants: about where the view from above looks, as far as it takes in. The server bounds both. */
public record RequestRoomsPacket(UUID colonyId, BlockPos focus, int reach) implements CustomPacketPayload {
    public static final Type<RequestRoomsPacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "request_rooms"));
    public static final StreamCodec<FriendlyByteBuf, RequestRoomsPacket> STREAM_CODEC = StreamCodec.composite(
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC, RequestRoomsPacket::colonyId,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS, RequestRoomsPacket::focus,
        ByteBufCodecs.VAR_INT, RequestRoomsPacket::reach,
        RequestRoomsPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

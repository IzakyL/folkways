package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/** The rooms the Rooms lens wants: about where the view from above looks, as far as it takes in. The server bounds both. */
public record RequestRoomsPacket(UUID colonyId, BlockPos focus, int reach) implements PlayPayload {
    public static final Type<RequestRoomsPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "request_rooms"));
    public static final PacketCodec<FriendlyByteBuf, RequestRoomsPacket> STREAM_CODEC = PacketCodec.composite(
        PacketFields.UUID_CODEC, RequestRoomsPacket::colonyId,
        PacketFields.BLOCK_POS, RequestRoomsPacket::focus,
        PacketFields.VAR_INT, RequestRoomsPacket::reach,
        RequestRoomsPacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

public record RequestColonyOverviewPacket(UUID colonyId, boolean recipesNeeded, List<UUID> unavailable)
        implements PlayPayload {
    public RequestColonyOverviewPacket(UUID colonyId) {
        this(colonyId, false, List.of());
    }

    public static final Type<RequestColonyOverviewPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "request_colony_overview")
    );
    public static final PacketCodec<FriendlyByteBuf, RequestColonyOverviewPacket> STREAM_CODEC =
        PacketCodec.composite(PacketFields.UUID_CODEC, RequestColonyOverviewPacket::colonyId,
            PacketFields.BOOL, RequestColonyOverviewPacket::recipesNeeded,
            SyncCodecs.capped(PacketFields.UUID_CODEC, 512), RequestColonyOverviewPacket::unavailable,
            RequestColonyOverviewPacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.ByteBufCodecs;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RequestColonyOverviewPacket(UUID colonyId, boolean recipesNeeded, List<UUID> unavailable)
        implements CustomPacketPayload {
    public RequestColonyOverviewPacket(UUID colonyId) {
        this(colonyId, false, List.of());
    }

    public static final Type<RequestColonyOverviewPacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "request_colony_overview")
    );
    public static final StreamCodec<FriendlyByteBuf, RequestColonyOverviewPacket> STREAM_CODEC =
        StreamCodec.composite(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC, RequestColonyOverviewPacket::colonyId,
            ByteBufCodecs.BOOL, RequestColonyOverviewPacket::recipesNeeded,
            SyncCodecs.capped(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC, 512), RequestColonyOverviewPacket::unavailable,
            RequestColonyOverviewPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

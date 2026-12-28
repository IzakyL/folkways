package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

public record CurrentColonyPacket(Optional<UUID> colonyId) implements PlayPayload {
    public static final Type<CurrentColonyPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "current_colony")
    );
    public static final PacketCodec<FriendlyByteBuf, CurrentColonyPacket> STREAM_CODEC = PacketCodec.composite(
        PacketFields.optional(PacketFields.UUID_CODEC), CurrentColonyPacket::colonyId,
        CurrentColonyPacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

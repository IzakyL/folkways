package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

public record ToggleColonyResidentPacket(UUID colonyId, int entityId) implements PlayPayload {
    public static final Type<ToggleColonyResidentPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "toggle_colony_resident")
    );
    public static final PacketCodec<FriendlyByteBuf, ToggleColonyResidentPacket> STREAM_CODEC = PacketCodec.composite(
        PacketFields.UUID_CODEC, ToggleColonyResidentPacket::colonyId,
        PacketFields.VAR_INT, ToggleColonyResidentPacket::entityId,
        ToggleColonyResidentPacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

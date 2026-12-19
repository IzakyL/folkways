package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.ByteBufCodecs;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ToggleColonyResidentPacket(UUID colonyId, int entityId) implements CustomPacketPayload {
    public static final Type<ToggleColonyResidentPacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "toggle_colony_resident")
    );
    public static final StreamCodec<FriendlyByteBuf, ToggleColonyResidentPacket> STREAM_CODEC = StreamCodec.composite(
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC, ToggleColonyResidentPacket::colonyId,
        ByteBufCodecs.VAR_INT, ToggleColonyResidentPacket::entityId,
        ToggleColonyResidentPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

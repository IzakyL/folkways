package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.ByteBufCodecs;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record CurrentColonyPacket(Optional<UUID> colonyId) implements CustomPacketPayload {
    public static final Type<CurrentColonyPacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "current_colony")
    );
    public static final StreamCodec<FriendlyByteBuf, CurrentColonyPacket> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.optional(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC), CurrentColonyPacket::colonyId,
        CurrentColonyPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

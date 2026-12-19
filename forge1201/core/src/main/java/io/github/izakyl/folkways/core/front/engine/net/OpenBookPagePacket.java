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

public record OpenBookPagePacket(UUID colonyId, ResourceLocation page, Optional<UUID> focus) implements CustomPacketPayload {
    public static final Type<OpenBookPagePacket> TYPE =
        new Type<>(new ResourceLocation(FolkwaysCoreMod.MOD_ID, "open_book_page"));
    public static final StreamCodec<FriendlyByteBuf, OpenBookPagePacket> STREAM_CODEC =
        StreamCodec.composite(
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC,
        OpenBookPagePacket::colonyId,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.RESOURCE_LOCATION,
        OpenBookPagePacket::page,
        ByteBufCodecs.optional(io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC),
        OpenBookPagePacket::focus,
        OpenBookPagePacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

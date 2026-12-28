package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record OpenBookPagePacket(UUID colonyId, ResourceLocation page, Optional<UUID> focus) implements PlayPayload {
    public static final Type<OpenBookPagePacket> TYPE =
        new Type<>(PlatformIds.of(FolkwaysCoreMod.MOD_ID, "open_book_page"));
    public static final PacketCodec<FriendlyByteBuf, OpenBookPagePacket> STREAM_CODEC =
        PacketCodec.composite(
        PacketFields.UUID_CODEC,
        OpenBookPagePacket::colonyId,
        PacketFields.RESOURCE_LOCATION,
        OpenBookPagePacket::page,
        PacketFields.optional(PacketFields.UUID_CODEC),
        OpenBookPagePacket::focus,
        OpenBookPagePacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

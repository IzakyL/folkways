package io.github.izakyl.folkways.core.front.api.ui;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public final class PanelMessages {
    private PanelMessages() {
    }

    public static void register(PlayChannel channel) {
        channel.toClient(Open.TYPE, Open.CODEC, packet -> PanelClient.open(packet));
        channel.toClient(Update.TYPE, Update.CODEC, packet -> PanelClient.update(packet));
        channel.toServer(Request.TYPE, Request.CODEC, (packet, player) -> PanelSession.receive(player, packet));
    }

    record Open(UUID session, boolean settled, Optional<ResourceLocation> page, Optional<BlockPos> block)
            implements PlayPayload {
        static final Type<Open> TYPE = new Type<>(PlatformIds.of("folkways_core", "panel_open"));
        static final PacketCodec<FriendlyByteBuf, Open> CODEC = PacketCodec.composite(
            PacketFields.UUID_CODEC, Open::session, PacketFields.BOOL, Open::settled,
            PacketFields.optional(PacketFields.RESOURCE_LOCATION), Open::page,
            PacketFields.optional(PacketFields.BLOCK_POS), Open::block, Open::new);

        @Override
        public Type<Open> type() {
            return TYPE;
        }
    }

    // A missing batch explicitly ends this session. A late close cannot dismiss a replacement screen.
    record Update(UUID session, Optional<CompoundTag> batch) implements PlayPayload {
        static final Type<Update> TYPE = new Type<>(PlatformIds.of("folkways_core", "panel_update"));
        static final PacketCodec<FriendlyByteBuf, Update> CODEC = PacketCodec.composite(
            PacketFields.UUID_CODEC, Update::session,
            PacketFields.optional(NativeFields.COMPOUND_TAG), Update::batch, Update::new);

        @Override
        public Type<Update> type() {
            return TYPE;
        }
    }

    record Request(UUID session, String action, CompoundTag data) implements PlayPayload {
        static final Type<Request> TYPE = new Type<>(PlatformIds.of("folkways_core", "panel_request"));
        static final PacketCodec<FriendlyByteBuf, Request> CODEC = PacketCodec.composite(
            PacketFields.UUID_CODEC, Request::session, PacketFields.stringUtf8(256), Request::action,
            PacketCodec.<FriendlyByteBuf, CompoundTag>of((buffer, tag) -> buffer.writeNbt(tag),
                buffer -> {
                    CompoundTag data = NativeFields.readTag(buffer, 256 * 1024L);
                    if (data == null) {
                        throw new io.netty.handler.codec.DecoderException("Missing panel request data");
                    }
                    return data;
                }), Request::data, Request::new);

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }
}

package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.item.BookGestures;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;

public record SetBookGesturePacket(InteractionHand hand, Shape.Gesture gesture)
    implements PlayPayload {

    public static final Type<SetBookGesturePacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "set_book_gesture")
    );
    public static final PacketCodec<FriendlyByteBuf, SetBookGesturePacket> STREAM_CODEC = PacketCodec.composite(
        PacketCodec.of(FriendlyByteBuf::writeEnum, buffer -> buffer.readEnum(InteractionHand.class)), SetBookGesturePacket::hand,
        BookGestures.STREAM_CODEC, SetBookGesturePacket::gesture,
        SetBookGesturePacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}

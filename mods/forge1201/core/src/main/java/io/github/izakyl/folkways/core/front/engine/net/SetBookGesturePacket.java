package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.item.BookGestures;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;


public record SetBookGesturePacket(InteractionHand hand, Shape.Gesture gesture)
    implements CustomPacketPayload {

    public static final Type<SetBookGesturePacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "set_book_gesture")
    );
    public static final StreamCodec<FriendlyByteBuf, SetBookGesturePacket> STREAM_CODEC = StreamCodec.composite(
        StreamCodec.of(FriendlyByteBuf::writeEnum, buffer -> buffer.readEnum(InteractionHand.class)), SetBookGesturePacket::hand,
        BookGestures.STREAM_CODEC, SetBookGesturePacket::gesture,
        SetBookGesturePacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

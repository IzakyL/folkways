package io.github.izakyl.folkways.core.front.engine.item;

import com.mojang.serialization.Codec;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.front.api.Shape;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.StringRepresentable;

public final class BookGestures {

    public static final Shape.Gesture DEFAULT = Shape.Gesture.POINT;

    public static final Codec<Shape.Gesture> CODEC = StringRepresentable.fromEnum(Shape.Gesture::values);
    public static final PacketCodec<FriendlyByteBuf, Shape.Gesture> STREAM_CODEC =
        PacketFields.idMapper(id -> Shape.Gesture.values()[id], Shape.Gesture::ordinal);

    private BookGestures() {
    }

    public static List<Shape.Gesture> offered() {
        return List.of(Shape.Gesture.values());
    }

    public static Shape.Gesture next(Shape.Gesture held) {
        List<Shape.Gesture> offered = offered();
        int at = offered.indexOf(held);
        return at < 0 ? offered.get(0) : offered.get((at + 1) % offered.size());
    }
}

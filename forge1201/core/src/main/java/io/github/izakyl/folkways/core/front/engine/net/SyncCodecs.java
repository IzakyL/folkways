package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

import io.github.izakyl.folkways.core.forge.net.StreamCodec;

final class SyncCodecs {

    private SyncCodecs() {
    }

    static <B extends net.minecraft.network.FriendlyByteBuf, T> StreamCodec<B, List<T>> capped(StreamCodec<? super B, T> element, int maxSize) {
        return StreamCodec.of((buffer, values) -> {
            int size = Math.min(values.size(), maxSize);
            buffer.writeVarInt(size);
            for (int i = 0; i < size; i++) {
                element.encode(buffer, values.get(i));
            }
        }, buffer -> {
            int count = buffer.readVarInt();
            List<T> values = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                T value = element.decode(buffer);
                if (i < maxSize) {
                    values.add(value);
                }
            }
            return List.copyOf(values);
        });
    }

    static <B extends FriendlyByteBuf> StreamCodec<B, List<Line>> lines(int max) {
        return StreamCodec.of((buffer, lines) -> Line.encodeAll(buffer, lines, max),
            buffer -> Line.decodeAll(buffer, max));
    }
}

package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

final class SyncCodecs {

    private SyncCodecs() {
    }

    static <B extends FriendlyByteBuf, T> PacketCodec<B, List<T>> capped(PacketCodec<? super B, T> element, int maxSize) {
        return PacketCodec.of((buffer, values) -> {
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

    static <B extends FriendlyByteBuf> PacketCodec<B, List<Line>> lines(int max) {
        return PacketCodec.of((buffer, lines) -> Line.encodeAll(buffer, lines, max),
            buffer -> Line.decodeAll(buffer, max));
    }
}

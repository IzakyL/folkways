package io.github.izakyl.folkways.core.build.district;

import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;

final class DistrictMessages {
    private DistrictMessages() {
    }

    private static final int MOST_CHARACTERS = 4 * 1024 * 1024;
    private static final int SLICE = 8192;

    static void split(int request, String op, String body, Consumer<Part> sender) {
        if (body.length() > MOST_CHARACTERS) {
            throw new IllegalArgumentException("District message exceeds the character limit");
        }
        int start = 0;
        do {
            int end = Math.min(start + SLICE, body.length());
            if (end < body.length() && Character.isHighSurrogate(body.charAt(end - 1))) {
                end--;
            }
            sender.accept(new Part(request, op, start, end == body.length(), body.substring(start, end)));
            start = end;
        } while (start < body.length());
    }

    // One in-flight message per connection. Both senders emit contiguous parts on their game thread.
    static void accept(Map<Connection, Pending> pending, Connection connection, UUID colony,
            Part part, Consumer<String> complete) {
        Pending previous = pending.remove(connection);
        if (part.offset() == 0) {
            previous = new Pending(colony, part.request(), part.op(), new StringBuilder());
        }
        if (previous == null || !java.util.Objects.equals(previous.colony(), colony)
                || previous.request() != part.request() || !previous.op().equals(part.op())
                || previous.body().length() != part.offset()
                || previous.body().length() + part.text().length() > MOST_CHARACTERS) {
            return;
        }
        previous.body().append(part.text());
        if (part.last()) {
            complete.accept(previous.body().toString());
        } else {
            pending.put(connection, previous);
        }
    }

    record Pending(UUID colony, int request, String op, StringBuilder body) {
    }

    record Part(int request, String op, int offset, boolean last, String text) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(request);
            buffer.writeUtf(op, 64);
            buffer.writeVarInt(offset);
            buffer.writeBoolean(last);
            buffer.writeUtf(text, SLICE * 3);
        }

        static Part decode(FriendlyByteBuf buffer) {
            return new Part(buffer.readVarInt(), buffer.readUtf(64), buffer.readVarInt(), buffer.readBoolean(),
                buffer.readUtf(SLICE));
        }
    }
}

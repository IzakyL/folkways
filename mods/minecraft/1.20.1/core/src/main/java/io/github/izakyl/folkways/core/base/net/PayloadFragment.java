package io.github.izakyl.folkways.core.base.net;

import java.io.ByteArrayOutputStream;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;

/** Allow large pages and blueprints while staying below the 32 KiB vanilla serverbound limit. */
public record PayloadFragment(int total, int offset, byte[] data) {
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    public static final int PART_BYTES = 30 * 1024;

    public PayloadFragment {
        if (total <= 0 || total > MAX_BYTES || offset < 0 || offset >= total || offset % PART_BYTES != 0
            || data.length != Math.min(PART_BYTES, total - offset)) {
            throw new IllegalArgumentException("Invalid play payload fragment");
        }
    }

    public static void split(FriendlyByteBuf input, Consumer<PayloadFragment> send) {
        int total = input.readableBytes();
        if (total <= 0 || total > MAX_BYTES) {
            throw new IllegalArgumentException("Invalid play payload length " + total);
        }
        for (int offset = 0; offset < total; offset += PART_BYTES) {
            byte[] data = new byte[Math.min(PART_BYTES, total - offset)];
            input.readBytes(data);
            send.accept(new PayloadFragment(total, offset, data));
        }
    }

    public static PayloadFragment read(FriendlyByteBuf buffer) {
        var part = new PayloadFragment(buffer.readVarInt(), buffer.readVarInt(), buffer.readByteArray(PART_BYTES));
        if (buffer.isReadable()) {
            throw new IllegalArgumentException("Trailing play payload bytes");
        }
        return part;
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeVarInt(total);
        buffer.writeVarInt(offset);
        buffer.writeByteArray(data);
    }

    /** Per connection, in Netty order. Allocate only for bytes actually received. */
    public static final class Assembly {
        private int total;
        private ByteArrayOutputStream pending;

        public byte[] accept(PayloadFragment part) {
            if (pending == null && part.offset == 0) {
                if (part.data.length == part.total) {
                    return part.data;
                }
                total = part.total;
                pending = new ByteArrayOutputStream(PART_BYTES);
            }
            if (pending == null || total != part.total || pending.size() != part.offset) {
                pending = null;
                throw new IllegalArgumentException("Out of order play payload fragment");
            }
            pending.writeBytes(part.data);
            if (pending.size() < total) {
                return null;
            }
            byte[] payload = pending.toByteArray();
            pending = null;
            return payload;
        }
    }
}

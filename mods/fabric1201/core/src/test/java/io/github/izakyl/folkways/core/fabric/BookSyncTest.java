package io.github.izakyl.folkways.core.fabric;

import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

public final class BookSyncTest {
    @BeforeClass
    public static void setup() {
        BookSync.register();
    }

    @Test
    public void transfersPageBoundariesAndTranslatedText() {
        var message = new BookSync(List.of(Component.literal("居民"), Component.translatable("item.minecraft.apple")));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            message.write(buffer);
            assertEquals(message, message.getType().read(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void rejectsInvalidLengthsBeforeReadingPages() {
        var packet = new BookSync(List.of(Component.empty()));
        for (int count : new int[]{-1, 0, 101, Integer.MAX_VALUE}) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                buffer.writeVarInt(count);
                var failure = assertThrows(RuntimeException.class, () -> packet.getType().read(buffer));
                assertTrue(failure.getCause() instanceof IllegalArgumentException);
            } finally {
                buffer.release();
            }
        }
    }
}

package io.github.izakyl.folkways.core.fabric;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.junit.BeforeClass;
import org.junit.Test;

public class BookSyncTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void preservesTranslatedPages() {
        var packet = new BookSync(List.of(Component.literal("居民"), Component.translatable("item.minecraft.apple")));
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            BookSync.CODEC.encode(buffer, packet);
            assertEquals(packet, BookSync.CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void rejectsEmptyAndOversizedBooks() {
        for (int size : new int[] {0, 101, Integer.MAX_VALUE}) {
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            try {
                buffer.writeVarInt(size);
                assertThrows(RuntimeException.class, () -> BookSync.CODEC.decode(buffer));
            } finally {
                buffer.release();
            }
        }
    }
}

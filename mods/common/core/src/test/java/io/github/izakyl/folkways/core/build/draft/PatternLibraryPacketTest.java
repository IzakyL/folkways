package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.netty.buffer.Unpooled;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class PatternLibraryPacketTest {
    @Test
    public void oversizedSourcesAreOmittedBeforeWritingTheCount() {
        var first = PlatformIds.of("example", "wall");
        var last = PlatformIds.of("example", "arch");
        var sources = new LinkedHashMap<ResourceLocation, String>();
        sources.put(first, "wall");
        sources.put(PlatformIds.of("example", "large"), "x".repeat(PatternLibraryPacket.MAX_SOURCE + 1));
        sources.put(last, "arch");
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            PatternLibraryPacket.STREAM_CODEC.encode(buffer, new PatternLibraryPacket(sources));
            buffer.markReaderIndex();
            assertEquals(2, buffer.readVarInt());
            assertEquals(first, buffer.readResourceLocation());
            assertEquals("wall", buffer.readUtf());
            assertEquals(last, buffer.readResourceLocation());
            assertEquals("arch", buffer.readUtf());
            assertEquals(0, buffer.readableBytes());

            buffer.resetReaderIndex();
            var decoded = PatternLibraryPacket.STREAM_CODEC.decode(buffer);
            assertEquals(List.of(first, last), List.copyOf(decoded.sources().keySet()));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }
}

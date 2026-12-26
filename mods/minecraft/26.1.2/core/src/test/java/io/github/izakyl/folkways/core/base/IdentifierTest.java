package io.github.izakyl.folkways.core.base;

import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class IdentifierTest {
    @Test
    public void identifiersStillUseNamespacedUtf8OnTheWire() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var codec = PacketFields.RESOURCE_LOCATION;
            codec.encode(buffer, PlatformIds.of("folkways", "rail/station"));
            assertEquals("folkways:rail/station", buffer.readUtf());
            buffer.writeUtf("minecraft:apple");
            assertEquals(PlatformIds.vanilla("apple"), codec.decode(buffer));
            assertEquals(PlatformIds.parse("apple"), PlatformIds.vanilla("apple"));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }
}

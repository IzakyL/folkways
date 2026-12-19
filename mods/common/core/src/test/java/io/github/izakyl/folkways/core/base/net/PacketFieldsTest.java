package io.github.izakyl.folkways.core.base.net;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class PacketFieldsTest {
    @Test
    public void boundedListsRejectBothNegativeAndExcessiveLengths() {
        var codec = PacketFields.VAR_INT.apply(PacketFields.list(1));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            assertThrows(EncoderException.class, () -> codec.encode(buffer, List.of(1, 2)));
            buffer.writeVarInt(-1);
            assertThrows(DecoderException.class, () -> codec.decode(buffer));
            buffer.writeVarInt(2);
            assertThrows(DecoderException.class, () -> codec.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void optionalNestedFieldsPreserveOrder() {
        var codec = PacketFields.optional(PacketFields.stringUtf8(12)).apply(PacketFields.list(4));
        var expected = List.of(Optional.of("first"), Optional.<String>empty(), Optional.of("last"));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buffer, expected);
            assertEquals(expected, codec.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }
}

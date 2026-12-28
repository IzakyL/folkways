package io.github.izakyl.folkways.core.front.engine.net;

import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class ToggleColonyResidentPacketTest {
    @Test
    public void colonyUuidPrecedesVariableLengthEntityId() {
        var packet = new ToggleColonyResidentPacket(new UUID(1, 2), 300);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ToggleColonyResidentPacket.STREAM_CODEC.encode(buffer, packet);
            buffer.markReaderIndex();
            assertEquals(packet.colonyId(), buffer.readUUID());
            assertEquals(packet.entityId(), buffer.readVarInt());
            assertEquals(0, buffer.readableBytes());

            buffer.resetReaderIndex();
            assertEquals(packet, ToggleColonyResidentPacket.STREAM_CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }
}

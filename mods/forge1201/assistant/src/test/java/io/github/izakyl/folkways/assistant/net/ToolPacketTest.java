package io.github.izakyl.folkways.assistant.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;

public class ToolPacketTest {

    @Test
    public void scratchLimitIsEnforcedOnDecode() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeByteArray(new byte[256 * 1024 + 1]);
            assertThrows(DecoderException.class, () -> ToolRequest.readScratch(buffer));
        } finally {
            buffer.release();
        }
    }

    @Test
    public void questionsCarryScratchAndLanguage() {
        var request = new ToolRequest(new UUID(1, 2), "print(help())", "{}", "石".repeat(21000), true, "zh_cn");
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ToolRequest.CODEC.encode(buffer, request);
            assertEquals(request, ToolRequest.CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void decisionsKeepTheExactRevisionAndRaiseFlag() {
        var request = new ActionRequest(new UUID(3, 4), "revision/7", true, true);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ActionRequest.CODEC.encode(buffer, request);
            assertEquals(request, ActionRequest.CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void historyReplyLimitCountsEncodedBytes() {
        assertThrows(IllegalArgumentException.class, () ->
            new ClientReadReply(new UUID(5, 6), true, "问".repeat(ClientReadReply.MAX_BYTES / 3 + 1)));
    }
}

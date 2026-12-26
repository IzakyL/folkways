package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.district.DistrictPackets.Answer;
import io.github.izakyl.folkways.core.build.district.DistrictPackets.Ask;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DistrictPacketsTest {
    @Test
    public void districtCodecsPreserveUnicodeAndEmptyMessages() {
        UUID colony = UUID.randomUUID();
        for (String text : List.of("街".repeat(8191) + "🌲" + "道".repeat(16000), "")) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                var request = new Ask(colony, 42, "paint", text);
                Ask.STREAM_CODEC.encode(buffer, request);
                if (!text.isEmpty()) {
                    assertTrue(buffer.readableBytes() > 32767);
                }
                assertEquals(request, Ask.STREAM_CODEC.decode(buffer));
                assertFalse(buffer.isReadable());

                var reply = new Answer(42, "paint", text);
                Answer.STREAM_CODEC.encode(buffer, reply);
                assertEquals(reply, Answer.STREAM_CODEC.decode(buffer));
                assertFalse(buffer.isReadable());
            } finally {
                buffer.release();
            }
        }
    }
}

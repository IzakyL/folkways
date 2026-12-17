package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.district.DistrictMessages.Part;
import io.github.izakyl.folkways.core.build.district.DistrictMessages.Pending;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class DistrictPacketsTest {
    @Test
    public void unicodeAndEmptyMessagesRoundTripWithinTheForgePacketLimit() {
        var pending = new HashMap<Connection, Pending>();
        var replies = new ArrayList<String>();
        UUID colony = UUID.randomUUID();
        String message = "街".repeat(8191) + "🌲" + "道".repeat(16000);
        for (String text : List.of(message, "")) {
            DistrictMessages.split(42, "paint", text, part -> {
                var buffer = new FriendlyByteBuf(Unpooled.buffer());
                try {
                    part.encode(buffer);
                    assertTrue(buffer.readableBytes() + 16 + 1 < 32767);
                    DistrictMessages.accept(pending, null, colony, Part.decode(buffer), replies::add);
                } finally {
                    buffer.release();
                }
            });
        }
        assertEquals(List.of(message, ""), replies);
        assertTrue(pending.isEmpty());
    }

    @Test
    public void fragmentsCannotCrossColonyOrRequestBoundaries() {
        var pending = new HashMap<Connection, Pending>();
        var replies = new ArrayList<String>();
        UUID colony = UUID.randomUUID();
        var first = new Part(1, "paint", 0, false, "a");
        var last = new Part(1, "paint", 1, true, "b");
        DistrictMessages.accept(pending, null, colony, first, replies::add);
        DistrictMessages.accept(pending, null, UUID.randomUUID(), last, replies::add);
        DistrictMessages.accept(pending, null, colony, first, replies::add);
        DistrictMessages.accept(pending, null, colony, new Part(2, "paint", 1, true, "b"), replies::add);
        assertTrue(replies.isEmpty());
        assertTrue(pending.isEmpty());
    }
}

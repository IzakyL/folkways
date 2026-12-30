package io.github.izakyl.folkways.talk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.front.api.read.Residents;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

public class TalkPacketTest {

    @Test
    public void roundTripMemberSnapshotAndPublicSpeaker() {
        var id = new UUID(1, 2);
        var partner = new UUID(3, 4);
        var reason = new Residents.Reason("food", -3);
        var snapshot = new Residents.Snapshot(id, Component.literal("A"), List.of(), -0.2,
            List.of(reason), List.of(), Optional.empty());
        var persona = new TalkPacket.PersonaContext(new ResourceLocation("test", "quiet"), "Quiet");
        var first = new TalkPacket.Speaker(id, 18, Topics.choose(snapshot), Optional.of(snapshot), Optional.of(persona));
        var second = new TalkPacket.Speaker(partner, 19, new Topics.Topic("rest", true), Optional.empty());
        var packet = new TalkPacket(new UUID(5, 6), 400, first, second, "chat", Optional.of(reason));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            TalkPacket.CODEC.encode(buffer, packet);
            var decoded = TalkPacket.CODEC.decode(buffer);
            assertEquals(packet, decoded);
            assertFalse(decoded.monologue());
            assertTrue(decoded.second().snapshot().isEmpty());
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }
}

package io.github.izakyl.folkways.core.forge.net;

import io.github.izakyl.folkways.core.card.net.CardWatch;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;

public class ChannelRegistryTest {
    @Test
    public void versionAndDirectionArePartOfTheChannelContract() {
        var event = new RegisterPayloadHandlersEvent();
        var registrar = event.registrar("1");
        registrar.playBidirectional(CardWatch.TYPE, CardWatch.STREAM_CODEC, (packet, context) -> {});
        assertEquals(event.serverbound.versions(), event.clientbound.versions());
        assertThrows(IllegalArgumentException.class,
            () -> registrar.playToClient(CardWatch.TYPE, CardWatch.STREAM_CODEC, (packet, context) -> {}));
        var other = new RegisterPayloadHandlersEvent();
        other.registrar("2").playToServer(CardWatch.TYPE, CardWatch.STREAM_CODEC, (packet, context) -> {});
        assertNotEquals(event.serverbound.versions(), other.serverbound.versions());
        var watch = new CardWatch(UUID.randomUUID(), UUID.randomUUID(), true);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            event.serverbound.write(buffer, watch);
            assertEquals(watch, event.clientbound.read(buffer));
        } finally {
            buffer.release();
        }
    }
}

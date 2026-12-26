package io.github.izakyl.folkways.core.forge.net;

import io.github.izakyl.folkways.core.command.combat.net.CombatControlPacket;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class ForgePayloadsTest {
    @Test
    public void selectionOnlyDecodesInItsRegisteredDirection() {
        var event = new RegisterPayloadHandlersEvent();
        var registrar = event.registrar("test");
        registrar.playToServer(CombatControlPacket.TYPE, CombatControlPacket.STREAM_CODEC, (packet, context) -> {});
        var selection = new CombatControlPacket(1L, UUID.randomUUID(), CombatControlPacket.Operation.SELECT,
            0, List.of(UUID.randomUUID(), UUID.randomUUID()));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            event.serverbound.write(buffer, selection);
            assertThrows(IllegalArgumentException.class, () -> event.clientbound.read(buffer));
            buffer.readerIndex(0);
            assertEquals(selection, event.serverbound.read(buffer));
            buffer.readerIndex(0);
            buffer.writeByte(1);
            assertThrows(IllegalArgumentException.class, () -> event.serverbound.read(buffer));
        } finally {
            buffer.release();
        }
        assertThrows(IllegalArgumentException.class, () -> new CombatControlPacket(2L, selection.colonyId(),
            CombatControlPacket.Operation.RECALL, 0, selection.residents()));
    }
}

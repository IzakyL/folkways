package io.github.izakyl.folkways.core.forge.net;

import io.github.izakyl.folkways.core.base.net.PayloadFragment;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class PayloadFragmentTest {
    @Test
    public void fragmentedMessagesStayWithinVanillaLimitsAndRoundTrip() {
        var assembly = new PayloadFragment.Assembly();
        for (int size : List.of(1, PayloadFragment.PART_BYTES, PayloadFragment.PART_BYTES + 1, 4194304)) {
            var data = new byte[size];
            new Random(size).nextBytes(data);
            var parts = new ArrayList<PayloadFragment>();
            var input = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
            try {
                PayloadFragment.split(input, parts::add);
            } finally {
                input.release();
            }
            for (int n = 0; n < parts.size(); n++) {
                var wire = new FriendlyByteBuf(Unpooled.buffer());
                try {
                    parts.get(n).write(wire);
                    assertTrue(wire.readableBytes() + 1 < 32767);
                    byte[] complete = assembly.accept(PayloadFragment.read(wire));
                    if (n + 1 == parts.size()) {
                        assertArrayEquals(data, complete);
                    } else {
                        assertNull(complete);
                    }
                } finally {
                    wire.release();
                }
            }
        }
    }

    @Test
    public void rejectsOversizedDuplicatedAndUnsolicitedFragments() {
        int block = PayloadFragment.PART_BYTES;
        var first = new PayloadFragment(block + 1, 0, new byte[block]);
        var last = new PayloadFragment(block + 1, block, new byte[1]);
        var assembly = new PayloadFragment.Assembly();
        assertThrows(IllegalArgumentException.class, () -> new PayloadFragment(Integer.MAX_VALUE, 0, first.data()));
        assertThrows(IllegalArgumentException.class, () -> assembly.accept(last));
        assertNull(assembly.accept(first));
        assertThrows(IllegalArgumentException.class, () -> assembly.accept(first));
        assertThrows(IllegalArgumentException.class, () -> assembly.accept(last));
    }
}

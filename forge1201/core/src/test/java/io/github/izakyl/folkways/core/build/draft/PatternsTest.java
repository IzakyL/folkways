package io.github.izakyl.folkways.core.build.draft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

public final class PatternsTest {
    private static final ResourceLocation ID = new ResourceLocation("example", "floor");

    @Test
    public void receivedScriptParsesAsZonePattern() {
        var packet = new PatternLibraryPacket(Map.of(ID, """
            accepts = ["zone"]
            def draw(site):
                return [part("floor", box(site.zone), ["minecraft:cobblestone"])]
            """));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            packet.encode(buffer);
            var decoded = PatternLibraryPacket.decode(buffer);
            var pattern = Pattern.inline(ID, decoded.sources().get(ID));
            assertTrue(pattern.accepts(new Hint.Zone(BlockPos.ZERO, new BlockPos(2, 0, 2))));
        } finally {
            buffer.release();
        }
    }

    @Test
    public void compressedTemplatesSurviveNetworkRoundTrip() throws Exception {
        var template = new CompoundTag();
        template.putString("author", "test");
        var stream = new ByteArrayOutputStream();
        NbtIo.writeCompressed(template, stream);
        var loaded = Templates.read(ID, () -> new ByteArrayInputStream(stream.toByteArray())).orElseThrow();
        var large = new CompoundTag();
        large.putByteArray("bytes", new byte[1_500_000]);
        var files = Map.of(ID, loaded, new ResourceLocation("example", "large"), large);
        var slices = new ArrayList<TemplateLibraryPacket>();
        TemplateLibraryPacket.send(files, slices::add);
        assertTrue(slices.size() > 2);
        var receiver = new TemplateLibraryPacket.Receiver();
        for (int i = 0; i < slices.size(); i++) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                slices.get(i).encode(buffer);
                assertTrue(buffer.readableBytes() < 1 << 20);
                var result = receiver.accept(TemplateLibraryPacket.decode(buffer));
                if (i == slices.size() - 1) {
                    assertEquals(files, result.orElseThrow());
                } else {
                    assertTrue(result.isEmpty());
                }
            } finally {
                buffer.release();
            }
        }
        TemplateLibraryPacket.send(Map.of(), packet -> assertEquals(Map.of(), receiver.accept(packet).orElseThrow()));
    }

    @Test
    public void rejectsOutOfOrderAndExcessTemplateSlices() {
        var receiver = new TemplateLibraryPacket.Receiver();
        var missingPrefix = new TemplateLibraryPacket(0, 1, 1, true, new byte[1]);
        assertThrows(DecoderException.class, () -> receiver.accept(missingPrefix));
        var excess = new TemplateLibraryPacket(0, 257, 0, true, new byte[1]);
        assertThrows(DecoderException.class, () -> receiver.accept(excess));
    }

    @Test
    public void splitDistributesRemainingCellsByWeight() throws Exception {
        var layout = Splits.resolve(12, List.of(Splits.parse("3", 0), Splits.parse("~1", 0),
            Splits.parse("~2", 0)), null, Splits.Rest.ERROR, false);
        assertEquals(List.of(3, 3, 6), layout.cuts().stream().map(Splits.Cut::size).toList());
    }
}

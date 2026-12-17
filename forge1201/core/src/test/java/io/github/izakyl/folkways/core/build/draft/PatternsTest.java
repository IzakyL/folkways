package io.github.izakyl.folkways.core.build.draft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.netty.buffer.Unpooled;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            new TemplateLibraryPacket(Map.of(ID, loaded)).encode(buffer);
            assertEquals(template, TemplateLibraryPacket.decode(buffer).files().get(ID));
        } finally {
            buffer.release();
        }
    }

    @Test
    public void splitDistributesRemainingCellsByWeight() throws Exception {
        var layout = Splits.resolve(12, List.of(Splits.parse("3", 0), Splits.parse("~1", 0),
            Splits.parse("~2", 0)), null, Splits.Rest.ERROR, false);
        assertEquals(List.of(3, 3, 6), layout.cuts().stream().map(Splits.Cut::size).toList());
    }
}

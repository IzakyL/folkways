package io.github.izakyl.folkways.core.facility.api.linkage;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.Test;

public final class LinkageTest {
    private static final BlockPos FIRST = BlockPos.ZERO;
    private static final BlockPos SECOND = FIRST.south();
    private static final BlockPos MIDDLE = FIRST.east();
    private static final BlockPos END = MIDDLE.east();
    private static final WorldPos REALM = WorldPos.of(Level.OVERWORLD, FIRST);

    @Test
    public void redstoneTables() {
        assertArrayEquals(Tables.of(i -> Math.max(0, i - 2)),
            Tables.compose(Tables.wire(), Tables.wire()), 0);
        assertEquals(0, Tables.repeater()[0], 0);
        assertEquals(15, Tables.repeater()[1], 0);
        assertEquals(0, Tables.comparator(6, false)[5], 0);
        assertEquals(6, Tables.comparator(6, false)[6], 0);
        assertEquals(3, Tables.comparator(6, true)[9], 0);
        assertEquals(0, Tables.comparator(6, true)[5], 0);
    }

    @Test
    public void kineticTablesAndThrottle() {
        double[] analog = Tables.analogTransmission();
        assertEquals(1, analog[0], 0);
        assertEquals(0, analog[15], 0);
        assertEquals(1 - 14 / 16.0, analog[14], 0);
        assertEquals(1, Tables.chainGearshift(false)[0], 0);
        assertEquals(1.125, Tables.chainGearshift(false)[1], 0);
        assertEquals(2, Tables.chainGearshift(false)[15], 0);
        assertEquals(0.5, Tables.chainGearshift(true)[15], 0);
        assertEquals(15, Tables.nearest(analog, 0));
        assertEquals(0, Tables.nearest(analog, 1));
        assertEquals(7, Tables.nearest(analog, 0.54));
        assertTrue(Tables.monotone(analog));
    }

    @Test
    public void knownMerge() {
        var result = analyze(Map.of(FIRST, link(MIDDLE, Tables.identity()), SECOND, link(MIDDLE, Tables.wire()),
            MIDDLE, link(END, Tables.repeater()), END, Linkage.Element.sink(END, Linkage.Effect.redstone)),
            List.of(FIRST, SECOND));
        assertTrue(result.rejected().isEmpty());
        var table = result.accepted().getFirst().table();
        assertEquals(256, table.length);
        assertEquals(0, table[1], 0);
        assertEquals(15, table[2], 0);
        assertEquals(15, table[16], 0);
    }

    @Test
    public void unknownMerge() {
        var unknown = new Linkage.Element(List.of(new Linkage.Port(END, Tables.identity())),
            List.of(), List.of(), Linkage.Merge.UNKNOWN);
        var result = analyze(Map.of(FIRST, link(MIDDLE, Tables.identity()), SECOND, link(MIDDLE, Tables.identity()),
            MIDDLE, unknown, END, Linkage.Element.sink(END, Linkage.Effect.redstone)), List.of(FIRST, SECOND));
        assertTrue(result.accepted().isEmpty());
        assertEquals(Linkage.Reason.UNKNOWN_MERGE, result.rejected().getFirst().reason());
        assertEquals(REALM.at(MIDDLE), result.rejected().getFirst().position());
    }

    @Test
    public void unknownIntermediateAndSink() {
        var unknown = new Linkage.Element(List.of(), List.of(),
            List.of(new Linkage.Problem(MIDDLE, Linkage.Reason.UNKNOWN_ELEMENT)));
        var result = analyze(Map.of(FIRST, link(MIDDLE, Tables.identity()), MIDDLE, unknown), List.of(FIRST));
        assertTrue(result.accepted().isEmpty());
        assertEquals(REALM.at(MIDDLE), result.rejected().getFirst().position());
        result = analyze(Map.of(FIRST, link(MIDDLE, Tables.identity()),
            MIDDLE, Linkage.Element.sink(MIDDLE, Linkage.Effect.redstone)), List.of(FIRST));
        assertEquals(REALM.at(MIDDLE), result.accepted().getFirst().effector());
        assertTrue(result.rejected().isEmpty());
    }

    @Test
    public void loop() {
        var result = analyze(Map.of(FIRST, link(MIDDLE, Tables.identity()), MIDDLE, link(END, Tables.identity()),
            END, link(FIRST, Tables.identity())), List.of(FIRST));
        assertEquals(Linkage.Reason.LOOP, result.rejected().getFirst().reason());
        assertEquals(REALM, result.rejected().getFirst().position());
    }

    private static Linkage.Element link(BlockPos target, double[] table) {
        return new Linkage.Element(List.of(new Linkage.Port(target, table)), List.of(), List.of());
    }

    private static Linkage.Result analyze(Map<BlockPos, Linkage.Element> cells, List<BlockPos> roots) {
        return Linkage.analyze((at, incoming) -> cells.getOrDefault(at, Linkage.Element.empty()), REALM, roots);
    }
}

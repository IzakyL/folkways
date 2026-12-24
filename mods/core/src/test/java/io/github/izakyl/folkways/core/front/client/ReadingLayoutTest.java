package io.github.izakyl.folkways.core.front.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.izakyl.folkways.core.front.client.ReadingLayout.Entry;
import io.github.izakyl.folkways.core.front.client.ReadingLayout.Placed;
import io.github.izakyl.folkways.core.front.client.ReadingLayout.Rect;
import io.github.izakyl.folkways.core.front.client.ReadingLayout.Rules;
import io.github.izakyl.folkways.core.front.client.ReadingLayout.Size;
import io.github.izakyl.folkways.core.front.client.ReadingLayout.Tier;
import io.github.izakyl.folkways.core.front.client.ReadingLayout.Unit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.Test;

public class ReadingLayoutTest {
    private static final float WIDTH = 480;
    private static final float HEIGHT = 270;
    private static final Rules RULES = Rules.DEFAULT;

    // A full card is tall, a line one row, a dot a speck; nothing about what they say.
    private static final ReadingLayout.Measure MEASURE = (unit, tier, more) -> switch (tier) {
        case FULL -> new Size(80, 40);
        case LINE -> new Size(60, 12);
        case DOT -> new Size(6, 6);
    };

    private static Entry entry(float x, float y, double distance) {
        return new Entry(UUID.randomUUID(), Optional.empty(), x, y, true, distance, false, false, false);
    }

    private static Entry with(Entry entry, Optional<UUID> group, boolean alarm, boolean selected, boolean pinned) {
        return new Entry(entry.id(), group, entry.x(), entry.y(), entry.onScreen(), entry.distance(), alarm, selected,
            pinned);
    }

    private static List<Placed> lay(List<Entry> entries, Set<UUID> unfolded, List<Rect> taken) {
        return ReadingLayout.lay(entries, unfolded, taken, WIDTH, HEIGHT, MEASURE, RULES);
    }

    private static Placed of(List<Placed> placed, Entry entry) {
        return placed.stream().filter(each -> each.unit() instanceof Unit.Single single
            && single.entry().id().equals(entry.id())).findFirst().orElseThrow();
    }

    // Each entry is shown or counted somewhere: a reading for itself, a group or marker for its members, a "+N".
    private static int accounted(List<Placed> placed) {
        int count = 0;
        for (Placed each : placed) {
            count += each.more() + switch (each.unit()) {
                case Unit.Single single -> 1;
                case Unit.Header header -> 0;
                default -> each.unit().entries().size();
            };
        }
        return count;
    }

    @Test
    public void showsLessTheFartherItStands() {
        Entry near = entry(100, 200, 10);
        Entry middle = entry(240, 200, 50);
        Entry far = entry(380, 200, 120);
        List<Placed> placed = lay(List.of(near, middle, far), Set.of(), List.of());
        assertEquals(Tier.FULL, of(placed, near).tier());
        assertEquals(Tier.LINE, of(placed, middle).tier());
        assertEquals(Tier.DOT, of(placed, far).tier());
    }

    @Test
    public void standsOnItsAnchorWhenThereIsRoom() {
        Entry alone = entry(200, 150, 10);
        Rect rect = of(lay(List.of(alone), Set.of(), List.of()), alone).rect();
        assertEquals(150, rect.bottom(), 0.01);
        assertEquals(200, (rect.left() + rect.right()) / 2, 0.01);
    }

    @Test
    public void neighboursStackWithoutOverlapAndCoverTheirAnchors() {
        List<Entry> entries = new ArrayList<>();
        for (int at = 0; at < 3; at++) {
            entries.add(entry(240 + at * 4, 200, 50));
        }
        List<Placed> placed = lay(entries, Set.of(), List.of());
        assertEquals(3, placed.size());
        for (int one = 0; one < placed.size(); one++) {
            for (int other = one + 1; other < placed.size(); other++) {
                assertFalse(placed.get(one).rect().overlaps(placed.get(other).rect()));
            }
        }
        for (Entry entry : entries) {
            Rect rect = of(placed, entry).rect();
            assertTrue("a reading keeps over its own column", rect.left() <= entry.x() && entry.x() <= rect.right());
            assertTrue("a reading rises rather than sinks while it can", rect.bottom() <= entry.y());
        }
    }

    @Test
    public void whatFitsNowhereIsCountedNotDropped() {
        List<Entry> entries = new ArrayList<>();
        for (int at = 0; at < 200; at++) {
            entries.add(entry(240, 135, 50));
        }
        List<Placed> placed = lay(entries, Set.of(), List.of());
        assertEquals(entries.size(), accounted(placed));
        assertTrue(placed.stream().anyMatch(each -> each.more() > 0));
    }

    @Test
    public void aCardCountingTheRestGrowsWithoutCoveringItsNeighbours() {
        // As the real cards do, a "+N" adds a row to a whole card and a word to a line.
        ReadingLayout.Measure measure = (unit, tier, more) -> switch (tier) {
            case FULL -> new Size(80, more > 0 ? 52 : 40);
            case LINE -> new Size(more > 0 ? 76 : 60, 12);
            case DOT -> new Size(more > 0 ? 14 : 6, 6);
        };
        List<Entry> entries = new ArrayList<>();
        for (int at = 0; at < 16; at++) {
            entries.add(entry(230 + at % 4 * 6, 120 + at / 4 * 6, 20));
        }
        List<Placed> placed = ReadingLayout.lay(entries, Set.of(), List.of(), WIDTH, HEIGHT, measure, RULES);
        assertEquals(entries.size(), accounted(placed));
        assertTrue(placed.stream().anyMatch(each -> each.more() > 0));
        for (Placed each : placed) {
            Size size = measure.size(each.unit(), each.tier(), each.more());
            assertEquals("a card's rectangle holds its +N", size.height(), each.rect().height(), 0.01);
        }
        for (int one = 0; one < placed.size(); one++) {
            for (int other = one + 1; other < placed.size(); other++) {
                assertFalse("cards overlap", placed.get(one).rect().overlaps(placed.get(other).rect()));
            }
        }
    }

    @Test
    public void warningsComeFirstAndAreNeverLessThanALine() {
        Entry near = entry(240, 135, 10);
        Entry warning = with(entry(240, 135, 120), Optional.empty(), true, false, false);
        // Only room for one card: the warning, though farther, takes it.
        Rect wall = new Rect(0, 0, WIDTH, 135 - 14);
        Rect floor = new Rect(0, 136, WIDTH, HEIGHT);
        List<Placed> placed = lay(List.of(near, warning), Set.of(), List.of(wall, floor));
        assertEquals(Tier.LINE, of(placed, warning).tier());
        assertEquals(2, accounted(placed));
    }

    @Test
    public void aGroupFoldsUntilOpenedOrOneOfItsIsSelected() {
        UUID ship = UUID.randomUUID();
        List<Entry> members = new ArrayList<>();
        for (int at = 0; at < 5; at++) {
            members.add(with(entry(100 + at * 40, 150, 20), Optional.of(ship), at == 0, false, false));
        }
        List<Placed> folded = lay(members, Set.of(), List.of());
        assertEquals(1, folded.size());
        Unit.Folded group = (Unit.Folded) folded.getFirst().unit();
        assertEquals(5, group.entries().size());
        assertEquals(1, group.alarms());

        List<Placed> opened = lay(members, Set.of(ship), List.of());
        assertEquals(1, opened.stream().filter(each -> each.unit() instanceof Unit.Header).count());
        assertEquals(5, opened.stream().filter(each -> each.unit() instanceof Unit.Single).count());

        List<Entry> chosen = new ArrayList<>(members);
        chosen.set(3, with(members.get(3), Optional.of(ship), false, true, false));
        assertEquals(5, lay(chosen, Set.of(), List.of()).stream()
            .filter(each -> each.unit() instanceof Unit.Single).count());
    }

    @Test
    public void besideASelectionTheRestDimToALine() {
        Entry chosen = with(entry(100, 200, 10), Optional.empty(), false, true, false);
        Entry other = entry(300, 200, 10);
        Entry pinned = with(entry(400, 200, 10), Optional.empty(), false, false, true);
        List<Placed> placed = lay(List.of(chosen, other, pinned), Set.of(), List.of());
        assertFalse(of(placed, chosen).dimmed());
        assertTrue(of(placed, other).dimmed());
        assertEquals(Tier.LINE, of(placed, other).tier());
        assertFalse(of(placed, pinned).dimmed());
        assertEquals(Tier.FULL, of(placed, pinned).tier());
    }

    @Test
    public void keepsOffWhatIsTaken() {
        Entry entry = entry(240, 200, 10);
        Rect dock = new Rect(150, 100, 330, 199);
        Rect rect = of(lay(List.of(entry), Set.of(), List.of(dock)), entry).rect();
        assertFalse(rect.overlaps(dock));
    }

    @Test
    public void offTheScreenIsMarkedAtTheEdgeTowardIt() {
        Entry left = new Entry(UUID.randomUUID(), Optional.empty(), -300, 135, false, 40, false, false, false);
        Entry right = new Entry(UUID.randomUUID(), Optional.empty(), 900, 140, false, 40, true, false, false);
        Entry rightToo = new Entry(UUID.randomUUID(), Optional.empty(), 900, 138, false, 40, false, false, true);
        List<Placed> placed = lay(List.of(left, right, rightToo), Set.of(), List.of());
        List<Unit.Edge> edges = placed.stream().map(Placed::unit).filter(Unit.Edge.class::isInstance)
            .map(Unit.Edge.class::cast).toList();
        assertEquals("an ordinary reading off the screen is not marked", 1, edges.size());
        Unit.Edge east = edges.stream().filter(edge -> edge.side() == ReadingLayout.Side.RIGHT).findFirst()
            .orElseThrow();
        assertEquals(2, east.entries().size());
        assertEquals("the warning speaks for its stretch of edge", right.id(), east.lead().id());
        Placed marker = placed.stream().filter(each -> each.unit() == east).findFirst().orElseThrow();
        assertEquals(WIDTH - RULES.edge(), marker.rect().right(), 0.01);
        assertEquals(Tier.LINE, marker.tier());
        assertEquals(2, accounted(placed));
    }

    @Test
    public void aCrowdedColonyLaysQuickly() {
        List<Entry> entries = new ArrayList<>();
        java.util.Random random = new java.util.Random(7);
        for (int at = 0; at < 2000; at++) {
            entries.add(entry(random.nextFloat() * WIDTH, random.nextFloat() * HEIGHT, random.nextDouble() * 100));
        }
        // The best of several runs: a cold JIT or a busy machine slows some of them, slow code slows them all.
        long best = Long.MAX_VALUE;
        for (int run = 0; run < 10; run++) {
            long start = System.nanoTime();
            List<Placed> placed = lay(entries, Set.of(), List.of());
            best = Math.min(best, System.nanoTime() - start);
            assertEquals(entries.size(), accounted(placed));
        }
        long millis = best / 1_000_000;
        assertTrue("took " + millis + " ms", millis < 250);
    }
}

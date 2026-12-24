package io.github.izakyl.folkways.core.front.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Lays out the readings the view from above wears in control mode, once a frame, in GUI pixels: which show, how much
 * of each, and where. It knows nothing of what a card says; the caller measures each card at each {@link Tier}.
 *
 * <ul>
 *   <li>How much: far off a reading is a {@link Tier#DOT}, nearer a {@link Tier#LINE}, near a {@link Tier#FULL}
 *   card. A pinned one is always full; one that warns is never less than a line; while something is selected the
 *   rest dim, and are never more than a line.</li>
 *   <li>Folding: the facilities of one building or ship fold into one card that says how many there are and how many
 *   warn, until it is unfolded or one of them is selected.</li>
 *   <li>Order: what warns, then what is selected, pinned, in a group, then nearest. Each takes the most it wants that
 *   fits, sliding a little or rising in rows above its anchor, and otherwise less; only what finds no room above at all
 *   sinks below it. What fits nowhere is counted on the nearest card shown as "+N", never dropped.</li>
 *   <li>Off screen: a reading that warns, is selected or is pinned whose anchor is off the screen is a marker at the
 *   edge toward it, one per stretch of edge, counting the rest; other readings off the screen are not shown.</li>
 * </ul>
 * Overlap is asked of a grid of what is placed, so a crowded frame costs about as much per card as a sparse one.
 */
final class ReadingLayout {

    /** How much of a card shows, least first. */
    enum Tier { DOT, LINE, FULL }

    /** Which edge of the screen a marker stands on. */
    enum Side { LEFT, TOP, RIGHT, BOTTOM }

    /**
     * The layout's numbers. Ranges are in blocks from the camera; lift and sink are shares of the screen's height, a
     * whole card's lift smaller, so a crowd of them reads as lines rather than climbing away from their anchors; the
     * rest are GUI pixels; {@code edge} is how far in from the screen's edges a marker stands, clear of the view's
     * own bars along them.
     */
    record Rules(double fullRange, double lineRange, float slide, float lift, float fullLift, float sink, float gap,
            float margin, float edge, float stretch, float cell) {
        static final Rules DEFAULT = new Rules(28, 72, 1 / 3F, 0.25F, 0.06F, 0.12F, 2, 4, 16, 40, 48);
    }

    /**
     * One reading: its facility, the group it folds into, where its anchor shows (off the screen, or mirrored when
     * behind the camera, when {@code onScreen} is false) and how far it stands from the camera.
     */
    record Entry(UUID id, Optional<UUID> group, float x, float y, boolean onScreen, double distance, boolean alarm,
            boolean selected, boolean pinned) {
        boolean important() {
            return alarm || selected || pinned;
        }
    }

    /** What is placed: a reading, a folded group, the heading of an unfolded group, or an edge marker. */
    sealed interface Unit {
        /** The entries it stands for, the one it is measured and anchored by first. */
        List<Entry> entries();

        default Entry lead() {
            return entries().getFirst();
        }

        default boolean alarm() {
            return entries().stream().anyMatch(Entry::alarm);
        }

        default int alarms() {
            return (int) entries().stream().filter(Entry::alarm).count();
        }

        record Single(Entry entry) implements Unit {
            @Override
            public List<Entry> entries() {
                return List.of(entry);
            }
        }

        record Folded(UUID group, List<Entry> entries) implements Unit {
        }

        record Header(UUID group, List<Entry> entries) implements Unit {
        }

        record Edge(Side side, List<Entry> entries) implements Unit {
        }
    }

    record Size(float width, float height) {
    }

    record Rect(float left, float top, float right, float bottom) {
        boolean overlaps(Rect other) {
            return left < other.right && other.left < right && top < other.bottom && other.top < bottom;
        }

        boolean contains(double x, double y) {
            return left <= x && x < right && top <= y && y < bottom;
        }

        float width() {
            return right - left;
        }

        float height() {
            return bottom - top;
        }

        Rect moved(float dx, float dy) {
            return new Rect(left + dx, top + dy, right + dx, bottom + dy);
        }
    }

    /** What the caller draws: the unit, how much of it, where, how many more it stands for, and whether it dims. */
    record Placed(Unit unit, Tier tier, Rect rect, int more, boolean dimmed) {
        Placed withMore(int more) {
            return new Placed(unit, tier, rect, more, dimmed);
        }
    }

    /** How big a unit's card is at a tier, in GUI pixels, padding included; {@code more} is its "+N", or 0. */
    @FunctionalInterface
    interface Measure {
        Size size(Unit unit, Tier tier, int more);
    }

    private ReadingLayout() {
    }

    /**
     * Lays out the entries on a screen of this size, keeping off what is {@code taken} (the dock, open windows).
     * Groups in {@code unfolded} show each of their facilities. The result is in drawing order.
     */
    static List<Placed> lay(List<Entry> entries, Set<UUID> unfolded, List<Rect> taken, float width, float height,
            Measure measure, Rules rules) {
        return lay(entries, false, unfolded, taken, width, height, measure, rules);
    }

    /** As above; {@code selecting} says something is selected even when its own reading is not among the entries. */
    static List<Placed> lay(List<Entry> entries, boolean selecting, Set<UUID> unfolded, List<Rect> taken, float width,
            float height, Measure measure, Rules rules) {
        Grid grid = new Grid(rules.cell());
        taken.forEach(grid::add);
        Rect screen = new Rect(rules.margin(), rules.margin(), width - rules.margin(), height - rules.margin());
        boolean anySelected = selecting || entries.stream().anyMatch(Entry::selected);
        List<Placed> placed = new ArrayList<>();

        // Markers first: they keep to the edges, where nothing on the screen wants to be. Only what warns, is selected
        // or is pinned is marked; the rest off the screen is simply out of view.
        List<Entry> off = entries.stream().filter(entry -> !entry.onScreen() && entry.important()).toList();
        Rect inside = new Rect(rules.edge(), rules.edge(), width - rules.edge(), height - rules.edge());
        for (Unit.Edge edge : edges(off, width, height, rules)) {
            place(edge, inside, edge.alarm() || edge.lead().selected() || edge.lead().pinned() ? Tier.LINE : Tier.DOT,
                anySelected && !edge.lead().important(), grid, placed, screen, measure, rules);
        }

        List<Unit> units = units(entries.stream().filter(Entry::onScreen).toList(), unfolded);
        units.sort(priority());
        for (Unit unit : units) {
            boolean dimmed = anySelected && unit.entries().stream().noneMatch(Entry::important);
            place(unit, screen, wanted(unit, dimmed, rules), dimmed, grid, placed, screen, measure, rules);
        }
        return placed;
    }

    /** Readings on the screen as they are shown: each alone, or folded with its group's others. */
    static List<Unit> units(List<Entry> onScreen, Set<UUID> unfolded) {
        Map<UUID, List<Entry>> groups = new LinkedHashMap<>();
        List<Unit> units = new ArrayList<>();
        for (Entry entry : onScreen) {
            // A pinned reading stands on its own, whatever it stands in.
            if (entry.group().isPresent() && !entry.pinned()) {
                groups.computeIfAbsent(entry.group().get(), id -> new ArrayList<>()).add(entry);
            } else {
                units.add(new Unit.Single(entry));
            }
        }
        groups.forEach((group, members) -> {
            List<Entry> sorted = new ArrayList<>(members);
            sorted.sort(Comparator.comparingDouble(Entry::distance));
            if (sorted.size() < 2) {
                units.add(new Unit.Single(sorted.getFirst()));
            } else if (unfolded.contains(group) || sorted.stream().anyMatch(Entry::selected)) {
                units.add(new Unit.Header(group, List.copyOf(sorted)));
                sorted.forEach(entry -> units.add(new Unit.Single(entry)));
            } else {
                units.add(new Unit.Folded(group, List.copyOf(sorted)));
            }
        });
        return units;
    }

    /** What warns, then what is selected, then pinned, then in a group, then nearest. */
    static Comparator<Unit> priority() {
        return Comparator.<Unit, Boolean>comparing(Unit::alarm).reversed()
            .thenComparing(Comparator.<Unit, Boolean>comparing(
                unit -> unit.entries().stream().anyMatch(Entry::selected)).reversed())
            .thenComparing(Comparator.<Unit, Boolean>comparing(
                unit -> unit.entries().stream().anyMatch(Entry::pinned)).reversed())
            .thenComparing(Comparator.<Unit, Boolean>comparing(
                unit -> !(unit instanceof Unit.Single single) || single.entry().group().isPresent()).reversed())
            // A group's heading goes before its readings, which then stand clear of it.
            .thenComparing(unit -> unit instanceof Unit.Header ? 0 : 1)
            .thenComparingDouble(unit -> unit.lead().distance());
    }

    /** The most of a unit shown, before room is asked. */
    static Tier wanted(Unit unit, boolean dimmed, Rules rules) {
        Entry lead = unit.lead();
        Tier tier = lead.distance() <= rules.fullRange() ? Tier.FULL
            : lead.distance() <= rules.lineRange() ? Tier.LINE : Tier.DOT;
        if (!(unit instanceof Unit.Single)) {
            // A group says only its name, its count and its warnings.
            return unit.alarm() || unit instanceof Unit.Header ? Tier.LINE : min(tier, Tier.LINE);
        }
        if (lead.pinned()) {
            return Tier.FULL;
        }
        if (dimmed) {
            tier = min(tier, Tier.LINE);
        }
        return lead.alarm() ? max(tier, Tier.LINE) : tier;
    }

    private static void place(Unit unit, Rect edges, Tier wanted, boolean dimmed, Grid grid, List<Placed> placed,
            Rect screen, Measure measure, Rules rules) {
        Entry lead = unit.lead();
        float x = unit instanceof Unit.Single ? lead.x() : (float) unit.entries().stream()
            .mapToDouble(Entry::x).average().orElse(lead.x());
        float y = unit instanceof Unit.Single ? lead.y() : (float) unit.entries().stream()
            .mapToDouble(Entry::y).min().orElse(lead.y());
        if (unit instanceof Unit.Edge) {
            x = lead.x();
            y = lead.y();
        }
        // Over its anchor at the most it wants, then less; only when even a dot finds no room over it, under it.
        for (int way = -1; way <= 1; way += 2) {
            for (int tier = wanted.ordinal(); tier >= 0; tier--) {
                Tier at = Tier.values()[tier];
                Size size = measure.size(unit, at, 0);
                Optional<Rect> rect = unit instanceof Unit.Edge edge
                    ? way < 0 ? along(edge.side(), x, y, size, grid, edges, rules) : Optional.empty()
                    : way < 0 ? above(x, y, size, at == Tier.FULL, grid, screen, rules)
                    : below(x, y, size, at == Tier.FULL, grid, screen, rules);
                if (rect.isPresent()) {
                    grid.add(rect.get());
                    placed.add(new Placed(unit, at, rect.get(), 0, dimmed));
                    return;
                }
            }
        }
        // Nowhere to stand: counted on the nearest card shown, or, with none to count it on, shown where it is. A "+N"
        // makes its card bigger, so the card grows in place and the count goes to the nearest one with room to grow.
        int count = unit instanceof Unit.Folded || unit instanceof Unit.Edge ? unit.entries().size() : 1;
        if (unit instanceof Unit.Header) {
            count = 0;
        }
        // One pass, asking for room only of cards nearer than the best so far: sorting them all for every reading that
        // fits nowhere is what would slow a crowded frame. Of equally near cards the first placed counts it.
        int nearest = -1;
        double nearestDistance = Double.POSITIVE_INFINITY;
        int roomy = -1;
        double roomyDistance = Double.POSITIVE_INFINITY;
        Rect roomyRect = null;
        for (int index = 0; index < placed.size(); index++) {
            Placed host = placed.get(index);
            if (host.unit() instanceof Unit.Edge != unit instanceof Unit.Edge) {
                continue;
            }
            Rect rect = host.rect();
            double dx = Math.max(0, Math.max(rect.left() - x, x - rect.right()));
            double dy = Math.max(0, Math.max(rect.top() - y, y - rect.bottom()));
            double distance = dx * dx + dy * dy;
            if (nearest < 0 || distance < nearestDistance) {
                nearest = index;
                nearestDistance = distance;
            }
            if (roomy < 0 || distance < roomyDistance) {
                Rect grown = grown(host, host.more() + count, measure, screen);
                if (grown.equals(rect) || grid.near(grown).stream()
                        .noneMatch(other -> !other.equals(rect) && other.overlaps(grown))) {
                    roomy = index;
                    roomyDistance = distance;
                    roomyRect = grown;
                }
            }
        }
        if (roomy >= 0) {
            Placed host = placed.get(roomy);
            grid.add(roomyRect);
            placed.set(roomy, new Placed(host.unit(), host.tier(), roomyRect, host.more() + count, host.dimmed()));
            return;
        }
        if (nearest >= 0) {
            // No card has room to grow: the nearest counts it anyway, rather than dropping it.
            Placed host = placed.get(nearest);
            placed.set(nearest, host.withMore(host.more() + count));
            return;
        }
        Size size = measure.size(unit, Tier.DOT, 0);
        Rect rect = new Rect(x - size.width() / 2, y - size.height(), x + size.width() / 2, y);
        grid.add(rect);
        placed.add(new Placed(unit, Tier.DOT, rect, 0, dimmed));
    }

    // A placed card measured again with its "+N": as wide about the same middle and as tall up from the same foot,
    // kept on the screen.
    private static Rect grown(Placed host, int more, Measure measure, Rect screen) {
        Rect rect = host.rect();
        Size size = measure.size(host.unit(), host.tier(), more);
        float width = Math.max(rect.width(), size.width());
        float height = Math.max(rect.height(), size.height());
        float middle = (rect.left() + rect.right()) / 2;
        float left = clamp(middle - width / 2, screen.left(), Math.max(screen.left(), screen.right() - width));
        float top = clamp(rect.bottom() - height, screen.top(), Math.max(screen.top(), screen.bottom() - height));
        return new Rect(left, top, left + width, top + height);
    }

    /**
     * Where a card of this size stands over its anchor: its bottom edge centred on it, slid at most a share of its
     * width, then raised row by row over what it meets, a whole card less far than a line.
     */
    static Optional<Rect> above(float x, float y, Size size, boolean whole, Grid grid, Rect screen, Rules rules) {
        if (size.width() > screen.width() || size.height() > screen.height()) {
            return Optional.empty();
        }
        // The margins are even, so their sum is the screen's height.
        float screenHeight = screen.bottom() + screen.top();
        float bottom = Math.min(Math.max(y, screen.top() + size.height()), screen.bottom());
        float lift = (whole ? rules.fullLift() : rules.lift()) * screenHeight;
        return rows(x, bottom, -1, size.width(), size.height(), size.width() * rules.slide(), y - lift, grid, screen,
            rules);
    }

    /** Where a card of this size hangs under its anchor, lowered row by row in the same way. */
    static Optional<Rect> below(float x, float y, Size size, boolean whole, Grid grid, Rect screen, Rules rules) {
        if (size.width() > screen.width() || size.height() > screen.height()) {
            return Optional.empty();
        }
        float screenHeight = screen.bottom() + screen.top();
        float top = Math.max(Math.min(y + rules.gap(), screen.bottom() - size.height()), screen.top());
        float sink = (whole ? rules.fullLift() : rules.sink()) * screenHeight;
        return rows(x, top + size.height(), 1, size.width(), size.height(), size.width() * rules.slide(),
            y + sink + size.height(), grid, screen, rules);
    }

    // Tries the row whose bottom is at {@code bottom}, then the next one up ({@code way} -1) or down (+1), until the
    // row's bottom passes {@code limit}.
    private static Optional<Rect> rows(float x, float bottom, int way, float width, float height, float slide,
            float limit, Grid grid, Rect screen, Rules rules) {
        float half = width / 2;
        while (way < 0 ? bottom >= limit : bottom <= limit) {
            float top = bottom - height;
            if (top < screen.top() || bottom > screen.bottom()) {
                return Optional.empty();
            }
            float left = Math.max(screen.left(), x - half - slide);
            float right = Math.min(screen.right(), x + half + slide);
            Rect band = new Rect(left, top, right, bottom);
            // The free stretch of the band around the anchor, between the nearest things on either side of it.
            float from = left;
            float to = right;
            float next = way < 0 ? Float.POSITIVE_INFINITY : Float.NEGATIVE_INFINITY;
            Rect wanted = new Rect(x - half, top, x + half, bottom);
            for (Rect other : grid.near(band)) {
                if (!other.overlaps(band)) {
                    continue;
                }
                if (other.right() <= x) {
                    from = Math.max(from, other.right() + rules.gap());
                } else if (other.left() >= x) {
                    to = Math.min(to, other.left() - rules.gap());
                } else {
                    from = Float.POSITIVE_INFINITY;
                }
                if (other.overlaps(wanted) || other.left() < x && other.right() > x) {
                    next = way < 0 ? Math.min(next, other.top() - rules.gap())
                        : Math.max(next, other.bottom() + rules.gap() + height);
                }
            }
            if (to - from >= width) {
                float left0 = Math.min(Math.max(x - half, from), to - width);
                return Optional.of(new Rect(left0, top, left0 + width, bottom));
            }
            if (Float.isInfinite(next) || (way < 0 ? next >= bottom : next <= bottom)) {
                // Whatever blocks the row is not in the way above or below: step by the card's own height.
                next = bottom + way * (height + rules.gap());
            }
            bottom = next;
        }
        return Optional.empty();
    }

    /** Where an edge marker stands: on its edge at its point, slid along the edge past what it meets. */
    private static Optional<Rect> along(Side side, float x, float y, Size size, Grid grid, Rect screen, Rules rules) {
        float width = size.width();
        float height = size.height();
        boolean across = side == Side.TOP || side == Side.BOTTOM;
        float left = switch (side) {
            case LEFT -> screen.left();
            case RIGHT -> screen.right() - width;
            default -> clamp(x - width / 2, screen.left(), screen.right() - width);
        };
        float top = switch (side) {
            case TOP -> screen.top();
            case BOTTOM -> screen.bottom() - height;
            default -> clamp(y - height / 2, screen.top(), screen.bottom() - height);
        };
        Rect start = new Rect(left, top, left + width, top + height);
        float step = (across ? width : height) + rules.gap();
        for (int tries = 0; tries <= 2 * (int) Math.ceil(rules.stretch() / step) + 2; tries++) {
            float shift = (tries + 1) / 2 * step * (tries % 2 == 0 ? 1 : -1);
            Rect rect = across ? start.moved(shift, 0) : start.moved(0, shift);
            if (rect.left() < screen.left() || rect.right() > screen.right() || rect.top() < screen.top()
                    || rect.bottom() > screen.bottom()) {
                continue;
            }
            if (grid.near(rect).stream().noneMatch(rect::overlaps)) {
                return Optional.of(rect);
            }
        }
        return Optional.empty();
    }

    /**
     * Gathers the readings off the screen into markers, one for each stretch of each edge, the most pressing first in
     * each. Where a marker points is where the line from the screen's middle to the anchor leaves the screen.
     */
    static List<Unit.Edge> edges(List<Entry> off, float width, float height, Rules rules) {
        Map<String, List<Entry>> stretches = new LinkedHashMap<>();
        Map<String, Entry> points = new HashMap<>();
        float cx = width / 2;
        float cy = height / 2;
        float inset = rules.margin();
        for (Entry entry : off) {
            float dx = entry.x() - cx;
            float dy = entry.y() - cy;
            if (dx == 0 && dy == 0) {
                dy = 1;
            }
            float tx = dx == 0 ? Float.POSITIVE_INFINITY : (cx - inset) / Math.abs(dx);
            float ty = dy == 0 ? Float.POSITIVE_INFINITY : (cy - inset) / Math.abs(dy);
            float t = Math.min(tx, ty);
            float px = cx + dx * t;
            float py = cy + dy * t;
            Side side = tx <= ty ? (dx < 0 ? Side.LEFT : Side.RIGHT) : (dy < 0 ? Side.TOP : Side.BOTTOM);
            float along = side == Side.LEFT || side == Side.RIGHT ? py : px;
            String key = side + ":" + (int) Math.floor(along / rules.stretch());
            stretches.computeIfAbsent(key, ignored -> new ArrayList<>()).add(entry);
            points.putIfAbsent(key, new Entry(entry.id(), entry.group(), px, py, false, entry.distance(),
                entry.alarm(), entry.selected(), entry.pinned()));
        }
        List<Unit.Edge> edges = new ArrayList<>();
        stretches.forEach((key, members) -> {
            List<Entry> sorted = new ArrayList<>(members);
            sorted.sort(Comparator.comparing(Entry::alarm).reversed()
                .thenComparing(Comparator.comparing(Entry::selected).reversed())
                .thenComparing(Comparator.comparing(Entry::pinned).reversed())
                .thenComparingDouble(Entry::distance));
            Entry at = points.get(key);
            Entry lead = sorted.getFirst();
            // The marker stands where its stretch's first reading leaves the screen, and speaks for its most pressing.
            sorted.set(0, new Entry(lead.id(), lead.group(), at.x(), at.y(), false, lead.distance(), lead.alarm(),
                lead.selected(), lead.pinned()));
            edges.add(new Unit.Edge(Side.valueOf(key.substring(0, key.indexOf(':'))), List.copyOf(sorted)));
        });
        edges.sort(Comparator.<Unit.Edge, Boolean>comparing(Unit::alarm).reversed());
        return edges;
    }

    private static Tier min(Tier a, Tier b) {
        return a.ordinal() <= b.ordinal() ? a : b;
    }

    private static Tier max(Tier a, Tier b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }

    private static float clamp(float value, float low, float high) {
        return Math.max(low, Math.min(high, value));
    }

    /** What is placed, in square cells, so asking what a rectangle meets reads only the cells it lies in. */
    static final class Grid {
        private final float cell;
        private final Map<Long, List<Rect>> cells = new HashMap<>();

        Grid(float cell) {
            this.cell = cell;
        }

        void add(Rect rect) {
            forCells(rect, key -> cells.computeIfAbsent(key, ignored -> new ArrayList<>()).add(rect));
        }

        /** Every rectangle in a cell the given one touches; some may not overlap it, and one may come twice. */
        List<Rect> near(Rect rect) {
            List<Rect> near = new ArrayList<>();
            forCells(rect, key -> {
                List<Rect> in = cells.get(key);
                if (in != null) {
                    near.addAll(in);
                }
            });
            return near;
        }

        private void forCells(Rect rect, java.util.function.LongConsumer each) {
            int x0 = (int) Math.floor(rect.left() / cell);
            int x1 = (int) Math.floor(rect.right() / cell);
            int y0 = (int) Math.floor(rect.top() / cell);
            int y1 = (int) Math.floor(rect.bottom() / cell);
            for (int cx = x0; cx <= x1; cx++) {
                for (int cy = y0; cy <= y1; cy++) {
                    each.accept(((long) cx << 32) ^ (cy & 0xFFFFFFFFL));
                }
            }
        }
    }
}

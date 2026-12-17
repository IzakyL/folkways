package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictKind;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictStrands;
import io.github.izakyl.folkways.core.build.district.DistrictStrands.Strand;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.SiteGround;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.Schema;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * How a right of way painted as a band of cells is handed to a pattern drawn along a path: the band's centre lines
 * cut into pieces, the stretches over water or a gap given to the kind's bridge, and where each drawn cell is stood on.
 */
final class DistrictPaths {

    private static final Logger LOGGER = LoggerFactory.getLogger(DistrictPaths.class);

    /** The longest stretch of line one road order draws. */
    private static final int MOST_ALONG = 48;
    /** How far a drawing may bank, kerb and light its way past the painted band. */
    private static final int REACH = 8;
    /** How far below the ground on either side a gap must fall before the way bridges it rather than fills it. */
    private static final int DEEPEST_FILL = 6;
    /** How far along the line the ground on either side of a gap is looked for. */
    private static final int BANKS = 16;
    /** The narrowest water a bridge is built over; a ditch is filled. */
    private static final int WIDEST_FORD = 2;
    /** The cosine below which a corner ends a stretch. */
    private static final double SHARP = 0.85;
    /** The flag a pattern raises its own gate with, and how far either side of a crossing its gate piece runs. */
    private static final String GATE = "gate";

    private DistrictPaths() {
    }

    /** One order: a stretch of a strand, the pattern that draws it, and the painted cells it answers for. */
    record Piece(Pattern pattern, List<BlockPos> points, List<BlockPos> ground, Set<Cell> owned, String key,
            int width, CompoundTag knobs, Set<Cell> crossings) {
    }

    /** What a kind draws its ways with: a right of way's own pattern, or a base kind's streets. */
    static String way(DistrictKind kind) {
        return kind.layer() == DistrictKind.Layer.RIGHT_OF_WAY ? kind.pattern() : kind.streetPattern();
    }

    static boolean drawsPaths(DistrictKind kind) {
        if (kind.field() != null) {
            return false;
        }
        Pattern pattern = resolve(kind, way(kind));
        return pattern != null && pattern.accepts(new Hint.Path(List.of(BlockPos.ZERO, BlockPos.ZERO.east())));
    }

    static boolean walls(Pattern pattern) {
        return pattern.knobs().settings().stream().anyMatch(knob ->
            knob instanceof Schema.Setting.Flag && knob.key().equals(GATE));
    }

    static Pattern resolve(DistrictKind kind, String written) {
        if (written.isEmpty()) {
            return null;
        }
        ResourceLocation id = written.contains(":") ? ResourceLocation.tryParse(written)
            : ResourceLocation.fromNamespaceAndPath(kind.id().getNamespace(), written);
        return id == null ? null : Patterns.find(id).orElse(null);
    }

    private static boolean separateLanes(DistrictKind kind) {
        return kind.layer() == DistrictKind.Layer.BASE
            && !kind.mountedStreets().getOrDefault("floor_stair", "").isEmpty();
    }

    /** The cells drawn along paths: all the right of way's own, but the crossings another pattern draws. */
    static Set<Cell> band(District district, DistrictKind kind) {
        // A base kind's reserved verge links are narrow lanes, drawn on their own terrain by its floor street.
        Set<Cell> band = new HashSet<>(separateLanes(kind) ? district.plan().streets() : district.plan().roads());
        district.plan().crossings().forEach((cell, written) -> {
            if (!written.equals(DistrictKind.SELF)) {
                band.remove(cell);
            }
        });
        return band;
    }

    /**
     * Where this right of way crosses another's way and draws the crossing itself: its own crossings, and the
     * crossings it made on the roads and streets of other districts that it runs through.
     */
    static Set<Cell> gates(Colony colony, District district, DistrictKind kind) {
        Set<Cell> result = new HashSet<>();
        district.plan().crossings().forEach((cell, written) -> {
            if (written.equals(DistrictKind.SELF)) {
                result.add(cell);
            }
        });
        Set<Cell> own = new HashSet<>(district.plan().roads());
        Set<Cell> others = new HashSet<>();
        for (District other : Districts.all(colony)) {
            if (!other.id().equals(district.id()) && other.dimension().equals(district.dimension())) {
                other.plan().crossings().forEach((cell, written) -> {
                    if (written.equals(DistrictKind.SELF)) {
                        others.add(cell);
                    }
                });
            }
        }
        // A crossing on another's road is this one's when it lies between this right of way's own cells.
        var queue = new ArrayDeque<Cell>();
        for (Cell cell : others) {
            if (net.minecraft.core.Direction.Plane.HORIZONTAL.stream().anyMatch(side -> own.contains(cell.move(side)))) {
                queue.add(cell);
            }
        }
        while (!queue.isEmpty()) {
            Cell at = queue.remove();
            if (!result.add(at)) {
                continue;
            }
            for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                if (others.contains(at.move(side))) {
                    queue.add(at.move(side));
                }
            }
        }
        return result;
    }

    /** The cells drawn along paths, with the crossings it draws on others' ways. */
    static Set<Cell> band(Colony colony, District district, DistrictKind kind) {
        Set<Cell> band = band(district, kind);
        if (!kind.network()) {
            band.addAll(gates(colony, district, kind));
        }
        return band;
    }

    /** The columns a path drawing of this district may place blocks in. */
    static Set<Cell> reach(Colony colony, District district, DistrictKind kind) {
        Set<Cell> band = band(colony, district, kind);
        Set<Cell> result = new HashSet<>(band);
        for (Cell cell : band) {
            for (int dx = -REACH; dx <= REACH; dx++) {
                for (int dz = -REACH; dz <= REACH; dz++) {
                    result.add(new Cell(cell.x() + dx, cell.z() + dz));
                }
            }
        }
        return result;
    }

    /**
     * A strand's pieces, nearest its start first. Where the ground falls away under the line, or the line runs over
     * water, the stretch from bank to bank is a bridge; the rest is the kind's own pattern, cut into stretches no
     * longer than one order draws. A stretch the pattern refused is tried again as two halves.
     */
    static List<Piece> pieces(ServerLevel level, Colony colony, District district, DistrictKind kind, Pattern main,
            Pattern bridge, Strand strand, Predicate<String> failed) {
        List<Cell> line = strand.line();
        int n = line.size();
        int[] ground = new int[n];
        int[] surface = new int[n];
        boolean[] wet = new boolean[n];
        for (int i = 0; i < n; i++) {
            Cell cell = line.get(i);
            if (!level.hasChunkAt(cell.x(), cell.z())) {
                LOGGER.debug("District {} strand {} skipped: unloaded cell {}", district.id(), strand.points(), cell);
                return List.of();
            }
            District.Terrain terrain = district.terrainAt(level, cell);
            wet[i] = terrain.wet();
            ground[i] = terrain.bed() - 1;
            surface[i] = terrain.top();
        }
        boolean[] span = new boolean[n];
        if (bridge != null) {
            for (int i = 0; i < n; i++) {
                int left = Integer.MIN_VALUE;
                int right = Integer.MIN_VALUE;
                for (int j = Math.max(0, i - BANKS); j < i; j++) {
                    left = Math.max(left, wet[j] ? surface[j] - 1 : ground[j]);
                }
                for (int j = i + 1; j <= Math.min(n - 1, i + BANKS); j++) {
                    right = Math.max(right, wet[j] ? surface[j] - 1 : ground[j]);
                }
                boolean low = left != Integer.MIN_VALUE && right != Integer.MIN_VALUE
                    && Math.min(left, right) - ground[i] > DEEPEST_FILL;
                span[i] = low || wet[i];
            }
            // A ditch is filled, and two spans with a step of ground between them are one bridge.
            for (int i = 0; i < n; ) {
                int j = i;
                while (j < n && span[j] == span[i]) {
                    j++;
                }
                boolean onlyWet = true;
                for (int k = i; k < j; k++) {
                    int depth = surface[k] - ground[k] - 1;
                    onlyWet &= (wet[k] && (main.wayLimits().wetDepth() == 0
                        || depth <= main.wayLimits().wetDepth())) || !span[k];
                }
                if (span[i] && onlyWet && j - i <= Math.min(WIDEST_FORD, Math.max(1, main.wayLimits().wetLength()))) {
                    for (int k = i; k < j; k++) {
                        span[k] = false;
                    }
                } else if (!span[i] && i > 0 && j < n && j - i <= 2) {
                    for (int k = i; k < j; k++) {
                        span[k] = true;
                    }
                }
                i = j;
            }
        }
        // A strand that ends against another way meets it at that way's height, so the two join in a stride.
        Set<Cell> band = band(colony, district, kind);
        Map<Cell, BlockPos> others = new HashMap<>();
        Map<Cell, District> owners = new HashMap<>();
        for (District other : Districts.all(colony)) {
            if (other.dimension().equals(district.dimension())) {
                other.filed().values().forEach(filing -> filing.street().ifPresent(at ->
                    others.putIfAbsent(new Cell(at.getX(), at.getZ()), at)));
                other.plan().roads().forEach(cell -> owners.putIfAbsent(cell, other));
            }
        }
        Set<Cell> ways = owners.keySet();
        for (int end : n > 1 ? new int[]{0, n - 1} : new int[]{0}) {
            Cell cell = line.get(end);
            for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                Cell next = cell.move(side);
                if (band.contains(next) || !ways.contains(next) || !level.hasChunkAt(next.x(), next.z())) {
                    continue;
                }
                BlockPos met = others.get(next);
                int feet = met != null ? met.getY() : owners.get(next).stance(level, next).getY();
                if (!wet[end] && Math.abs(feet - 1 - ground[end]) >= 1) {
                    ground[end] = feet - 1;
                }
                break;
            }
        }
        List<int[]> bridges = new ArrayList<>();
        for (int i = 0; i < n; ) {
            if (!span[i]) {
                i++;
                continue;
            }
            int j = i;
            while (j + 1 < n && span[j + 1]) {
                j++;
            }
            int a = Math.max(0, i - 1);
            int b = Math.min(n - 1, j + 1);
            int minimum = Math.max(2, bridge.wayLimits().minimum());
            while (wallLength(line, a, b) < minimum && (a > 0 || b < n - 1)) {
                if (a > 0) {
                    a--;
                }
                if (wallLength(line, a, b) < minimum && b < n - 1) {
                    b++;
                }
            }
            // Avoid ending either adjoining road in a sub-minimum fragment.
            if (a < main.wayLimits().minimum()) {
                a = 0;
            }
            if (n - 1 - b < main.wayLimits().minimum()) {
                b = n - 1;
            }
            if (!bridges.isEmpty() && bridges.get(bridges.size() - 1)[1] + main.wayLimits().minimum() >= a) {
                bridges.get(bridges.size() - 1)[1] = Math.max(bridges.get(bridges.size() - 1)[1], b);
            } else {
                bridges.add(new int[]{a, b});
            }
            i = j + 1;
        }
        int[] owner = owners(strand);
        // A gate the right of way builds itself stands where the line crosses a road: the piece is centred on the
        // crossing, so the pattern's one gate falls there, and every other piece is drawn without one.
        boolean gated = walls(main);
        List<int[]> special = new ArrayList<>();
        bridges.forEach(range -> special.add(new int[]{range[0], range[1], 1}));
        special.sort(java.util.Comparator.comparingInt(range -> range[0]));
        CompoundTag plain = new CompoundTag();
        if (gated) {
            plain.putBoolean(GATE, false);
        }
        List<Piece> result = new ArrayList<>();
        int from = 0;
        for (int[] range : special) {
            if (range[0] - 1 >= from) {
                roads(level, district, kind, main, strand, ground, surface, wet, owner, from, range[0] - 1,
                    range[0], failed, plain, gated, result);
            }
            int a = range[0];
            int b = range[1];
            int head = wet[a] ? surface[a] : ground[a];
            int tail = wet[b] ? surface[b] : ground[b];
            int rise = (int) (wallLength(line, a, b) / Math.max(1, bridge.wayLimits().gradeRun()));
            head = Math.max(head, tail - rise);
            tail = Math.max(tail, head - rise);
            result.add(piece(level, district, bridge, strand, ground, surface, wet, owner, a, b,
                List.of(a, b), new CompoundTag(), head, tail));
            from = range[1] + 1;
        }
        if (from <= n - 1) {
            roads(level, district, kind, main, strand, ground, surface, wet, owner, from, n - 1,
                n - 1, failed, plain, gated, result);
        }
        // A wall is handed the crossings on its stretch, and raises a gatehouse or an arch at each.
        if (gated && (!district.knobs().contains(GATE) || district.knobs().getBoolean(GATE))) {
            Set<Cell> crossed = gates(colony, district, kind);
            List<Cell> cells = new ArrayList<>(strand.owned());
            cells.sort(Cell::compareTo);
            for (int k = 0; k < result.size(); k++) {
                Piece piece = result.get(k);
                Set<Cell> marked = new HashSet<>();
                for (int c = 0; c < cells.size(); c++) {
                    if (piece.owned().contains(cells.get(c)) && crossed.contains(cells.get(c))
                            && crossed.contains(line.get(owner[c]))) {
                        marked.add(line.get(owner[c]));
                    }
                }
                result.set(k, new Piece(piece.pattern(), piece.points(), piece.ground(), piece.owned(), piece.key(),
                    piece.width(), piece.knobs(), Set.copyOf(marked)));
            }
        }
        result.removeIf(piece -> {
            boolean invalid = piece.pattern() != null && (piece.owned().isEmpty() || piece.points().size() < 2
                || piece.points().getFirst().equals(piece.points().get(piece.points().size() - 1)) && piece.points().size() == 2);
            if (invalid) {
                LOGGER.debug("District {} piece {} skipped: no owned cells or degenerate path", district.id(), piece.key());
            }
            return invalid;
        });
        return result;
    }

    /**
     * The kind's own stretches from one line cell to another, the drawn line running on to meet what follows. A
     * sharp corner ends a stretch, so each piece turns gently or not at all, and a long run is cut evenly.
     */
    private static void roads(ServerLevel level, District district, DistrictKind kind, Pattern main, Strand strand,
            int[] ground, int[] surface, boolean[] wet, int[] owner, int first, int last, int reach,
            Predicate<String> failed, CompoundTag knobs, boolean wall, List<Piece> result) {
        List<Cell> line = strand.line();
        if (wall) {
            // Plan all towers, wall walks and crossings together so there are no artificial end towers.
            int lo = Math.max(0, first - 1);
            int hi = Math.min(line.size() - 1, Math.max(reach, lo + 1));
            wall(level, district, main, strand, ground, surface, wet, owner, first, last, lo, hi,
                failed, knobs, result);
            return;
        }
        // Both pieces draw across a cut, but clipping leaves the two neighbouring columns to different pieces.
        // Use the painted height of the earlier column for both ends, even after one of them has been built.
        Map<Cell, Integer> jointGround = new HashMap<>();
        district.cells().stream().filter(surfaceCell -> surfaceCell.floor()).forEach(surfaceCell ->
            jointGround.merge(surfaceCell.column(), surfaceCell.block().getY(), Math::min));
        List<Integer> cuts = new ArrayList<>(List.of(first));
        List<Integer> bends = corners(line, first, last);
        for (int k = 1; k < bends.size() - 1; k++) {
            int at = bends.get(k);
            Cell before = line.get(bends.get(k - 1));
            Cell here = line.get(at);
            Cell after = line.get(bends.get(k + 1));
            double ax = here.x() - before.x();
            double az = here.z() - before.z();
            double bx = after.x() - here.x();
            double bz = after.z() - here.z();
            double turn = (ax * bx + az * bz) / Math.max(1e-9, Math.hypot(ax, az) * Math.hypot(bx, bz));
            if (turn < SHARP && at - cuts.get(cuts.size() - 1) >= MOST_ALONG / 4 && last - at >= MOST_ALONG / 4) {
                cuts.add(at);
            }
        }
        cuts.add(last + 1);
        for (int c = 0; c < cuts.size() - 1; c++) {
            int start = cuts.get(c);
            int stop = cuts.get(c + 1) - 1;
            int count = Math.max(1, (stop - start + MOST_ALONG) / MOST_ALONG);
            for (int k = 0; k < count; k++) {
                int a = start + (stop - start + 1) * k / count;
                int b = start + (stop - start + 1) * (k + 1) / count - 1;
                int end = k == count - 1 && c == cuts.size() - 2 ? reach : b + 1;
                int lo = Math.max(0, a - 1);
                int hi = Math.min(line.size() - 1, Math.max(end, lo + 1));
                int head = a > first ? jointGround.getOrDefault(line.get(a - 1), ground[a - 1]) : ground[lo];
                int tail = b < last ? jointGround.getOrDefault(line.get(b), ground[b]) : ground[hi];
                stretch(level, district, main, strand, ground, surface, wet, owner, a, b, end,
                    head, tail, jointGround, failed, knobs, result);
            }
        }
    }

    private static void wall(ServerLevel level, District district, Pattern main, Strand strand,
            int[] ground, int[] surface, boolean[] wet, int[] owner, int first, int last, int lo, int hi,
            Predicate<String> failed, CompoundTag knobs, List<Piece> result) {
        List<Cell> line = strand.line();
        List<Integer> points = walled(line, lo, hi, strand.width(), main.wayLimits().widthMargin());
        if (points.isEmpty()) {
            LOGGER.debug("District {} wall {} skipped: no valid stretches", district.id(), strand.points());
            return;
        }
        // A genuine sharp turn needs two walls meeting at the corner, not a shortcut across the painted band.
        for (int k = 1; k + 1 < points.size(); k++) {
            int cut = points.get(k);
            if (turnsBack(line, points.get(k - 1), cut, points.get(k + 1))) {
                wall(level, district, main, strand, ground, surface, wet, owner, first, cut - 1, lo, cut,
                    failed, knobs, result);
                wall(level, district, main, strand, ground, surface, wet, owner, cut, last, cut, hi,
                    failed, knobs, result);
                return;
            }
        }
        Piece whole = piece(level, district, main, strand, ground, surface, wet, owner, first, last, points, knobs);
        if (failed.test(whole.key())) {
            // A refusal concerns this drawing, not every run on its line. Find a cut that leaves two valid walls.
            int middle = (first + last) / 2;
            for (int offset = 0; offset <= last - first; offset++) {
                int cut = middle + (offset % 2 == 0 ? offset / 2 : -(offset + 1) / 2);
                if (cut <= first || cut >= last
                        || walled(line, lo, cut, strand.width(), main.wayLimits().widthMargin()).isEmpty()
                        || walled(line, cut, hi, strand.width(), main.wayLimits().widthMargin()).isEmpty()) {
                    continue;
                }
                wall(level, district, main, strand, ground, surface, wet, owner, first, cut - 1, lo, cut,
                    failed, knobs, result);
                wall(level, district, main, strand, ground, surface, wet, owner, cut, last, cut, hi,
                    failed, knobs, result);
                return;
            }
        }
        result.add(whole);
    }

    /** Merge sub-minimum spurs into the connected strand rather than filing an undrawable order. */
    static List<Strand> mergeShortStrands(List<Strand> strands, Pattern main) {
        List<Strand> kept = new ArrayList<>();
        Set<Cell> dropped = new HashSet<>();
        for (Strand strand : strands) {
            boolean shortWall = walls(main) && walled(strand.line(), 0, strand.line().size() - 1, strand.width(),
                main.wayLimits().widthMargin()).isEmpty();
            boolean shortWay = main.wayLimits().minimum() > 0
                && horizontalLength(strand.line()) < main.wayLimits().minimum();
            boolean connected = strands.stream().anyMatch(other -> other != strand
                && horizontalLength(other.line()) >= main.wayLimits().minimum()
                && strand.line().stream().anyMatch(other.line()::contains));
            if (shortWall || (shortWay && connected)) {
                dropped.addAll(strand.owned());
            } else {
                kept.add(strand);
            }
        }
        if (dropped.isEmpty() || kept.isEmpty()) {
            return kept;
        }
        List<Set<Cell>> owned = new ArrayList<>();
        var queue = new ArrayDeque<Cell>();
        Map<Cell, Integer> owners = new HashMap<>();
        for (int i = 0; i < kept.size(); i++) {
            Set<Cell> cells = new HashSet<>(kept.get(i).owned());
            owned.add(cells);
            for (Cell cell : cells.stream().sorted().toList()) {
                owners.put(cell, i);
                queue.add(cell);
            }
        }
        while (!queue.isEmpty() && !dropped.isEmpty()) {
            Cell at = queue.remove();
            for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                Cell next = at.move(side);
                if (dropped.remove(next)) {
                    int index = owners.get(at);
                    owners.put(next, index);
                    owned.get(index).add(next);
                    queue.add(next);
                }
            }
        }
        if (!dropped.isEmpty()) {
            LOGGER.debug("Way has {} painted cells without a connected drawable strand", dropped.size());
        }
        for (int i = 0; i < kept.size(); i++) {
            Strand strand = kept.get(i);
            kept.set(i, new Strand(strand.line(), strand.points(), strand.width(), owned.get(i)));
        }
        return List.copyOf(kept);
    }

    private static double horizontalLength(List<Cell> line) {
        double length = 0;
        for (int i = 1; i < line.size(); i++) {
            Cell a = line.get(i - 1);
            Cell b = line.get(i);
            length += Math.hypot(a.x() - b.x(), a.z() - b.z());
        }
        return length;
    }

    private static void stretch(ServerLevel level, District district, Pattern main, Strand strand,
            int[] ground, int[] surface, boolean[] wet, int[] owner, int a, int b, int end,
            int head, int tail, Map<Cell, Integer> jointGround, Predicate<String> failed, CompoundTag knobs,
            List<Piece> result) {
        int lo = Math.max(0, a - 1);
        int hi = Math.min(strand.line().size() - 1, Math.max(end, lo + 1));
        Piece whole = piece(level, district, main, strand, ground, surface, wet, owner, a, b,
            corners(strand.line(), lo, hi), knobs, head, tail);
        if (failed.test(whole.key()) && b - a >= 8) {
            int middle = (a + b) / 2;
            int height = jointGround.getOrDefault(strand.line().get(middle), ground[middle]);
            stretch(level, district, main, strand, ground, surface, wet, owner, a, middle, middle + 1,
                head, height, jointGround, failed, knobs, result);
            stretch(level, district, main, strand, ground, surface, wet, owner, middle + 1, b, end,
                height, tail, jointGround, failed, knobs, result);
            return;
        }
        result.add(constrained(level, district, whole));
    }

    /** Fit a road profile to its declared grade and size before handing it to the pattern. */
    static Piece constrained(ServerLevel level, District district, Piece piece) {
        var limits = piece.pattern().wayLimits();
        if (limits.minimum() == 0 || limits.landing() > 0 || piece.points().size() < 2) {
            return piece;
        }
        List<BlockPos> points = new ArrayList<>(piece.points());
        if (limits.wetDepth() > 0 && points.size() == 2) {
            // A shore running alongside a road is not a river to span. Move the centre just far enough
            // inland to give all the travel lanes dry ground, while keeping the painted band's ownership.
            BlockPos head = points.getFirst();
            BlockPos tail = points.get(points.size() - 1);
            int width = piece.width();
            if (dryRun(district, head, tail, 1) && !dryRun(district, head, tail, width)) {
                int dx = Integer.signum(tail.getZ() - head.getZ());
                int dz = -Integer.signum(tail.getX() - head.getX());
                for (int shift = 1; shift <= width / 2; shift++) {
                    boolean found = false;
                    for (int side : new int[]{-shift, shift}) {
                        BlockPos a = head.offset(dx * side, 0, dz * side);
                        BlockPos b = tail.offset(dx * side, 0, dz * side);
                        if (dryRun(district, a, b, width)) {
                            points.set(0, district.stance(level, new Cell(a.getX(), a.getZ())).below());
                            points.set(1, district.stance(level, new Cell(b.getX(), b.getZ())).below());
                            found = true;
                            break;
                        }
                    }
                    if (found) {
                        break;
                    }
                }
            }
        }
        double length = pathLength(points);
        if (length < limits.minimum()) {
            BlockPos a = points.getFirst();
            BlockPos b = points.get(points.size() - 1);
            int dx = Integer.signum(b.getX() - a.getX());
            int dz = Integer.signum(b.getZ() - a.getZ());
            if (dx != 0 || dz != 0) {
                while (length < limits.minimum()) {
                    b = b.offset(dx, 0, dz);
                    points.set(points.size() - 1, b);
                    length = pathLength(points);
                }
            }
        }
        if (limits.gradeRun() > 0 && length > 0) {
            BlockPos head = points.getFirst();
            BlockPos tail = points.get(points.size() - 1);
            // Corners consume part of the climbing distance in level landings. A gentle straight profile
            // is preferable to a rejected cliff cut. Keep both ends where the grade allows it.
            double run = Math.max(0, length - Math.max(0, points.size() - 2) * piece.width());
            int rise = (int) (run / limits.gradeRun());
            if (points.size() == 2 && limits.wetDepth() > 0 && length >= limits.minimum()
                    && Math.abs(head.getY() - tail.getY()) > rise) {
                // Lengthen a steep straight run into its surveyed approaches where those approaches
                // actually meet the same ground. Do not trade one cliff for another at either end.
                int dx = Integer.signum(tail.getX() - head.getX());
                int dz = Integer.signum(tail.getZ() - head.getZ());
                BlockPos low = head;
                BlockPos high = tail;
                for (int distance = 1; distance <= REACH && Math.abs(head.getY() - tail.getY()) > rise; distance++) {
                    BlockPos before = head.offset(-dx * distance, 0, -dz * distance);
                    BlockPos after = tail.offset(dx * distance, 0, dz * distance);
                    if (approachGround(district, before, head.getY())) {
                        low = before;
                    }
                    if (approachGround(district, after, tail.getY())) {
                        high = after;
                    }
                    rise = (int) (horizontal(low, high) / limits.gradeRun());
                }
                if (Math.abs(head.getY() - tail.getY()) <= rise) {
                    head = low;
                    tail = high;
                    points.set(0, head);
                    points.set(1, tail);
                    length = horizontal(head, tail);
                } else {
                    rise = (int) (run / limits.gradeRun());
                }
            }
            if (Math.abs(head.getY() - tail.getY()) > rise) {
                int middle = (head.getY() + tail.getY()) / 2;
                int sign = Integer.signum(tail.getY() - head.getY());
                points.set(0, head.atY(middle - sign * (rise / 2)));
                points.set(points.size() - 1, tail.atY(middle + sign * (rise - rise / 2)));
                // Explicit intermediate heights must lie on the same grade as the adjusted ends.
                double distance = 0;
                for (int i = 1; i < points.size() - 1; i++) {
                    distance += horizontal(points.get(i - 1), points.get(i));
                    int y = (int) Math.round(points.getFirst().getY() + sign * rise * distance / length);
                    points.set(i, points.get(i).atY(y));
                }
            }
        }
        return new Piece(piece.pattern(), List.copyOf(points), piece.ground(), piece.owned(), piece.key(),
            piece.width(), piece.knobs(), piece.crossings());
    }

    private static boolean dryRun(District district, BlockPos from, BlockPos to, int width) {
        int steps = Math.max(1, (int) Math.ceil(horizontal(from, to)));
        double ux = (to.getX() - from.getX()) / (double) steps;
        double uz = (to.getZ() - from.getZ()) / (double) steps;
        for (int i = 0; i <= steps; i++) {
            for (int side = -width / 2; side <= width / 2; side++) {
                Cell cell = new Cell((int) Math.round(from.getX() + ux * i - uz * side),
                    (int) Math.round(from.getZ() + uz * i + ux * side));
                var terrain = district.terrain().get(cell);
                if (terrain == null || terrain.wet()) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean approachGround(District district, BlockPos at, int height) {
        var terrain = district.terrain().get(new Cell(at.getX(), at.getZ()));
        return terrain != null && !terrain.wet() && Math.abs(terrain.top() - 1 - height) <= 1;
    }

    /** Retry the particular constraint the drawing could not satisfy, before dividing the piece. */
    static Piece recover(ServerLevel level, District district, Piece piece, Pattern bridge, String refusal) {
        if (refusal == null || piece.points().size() < 2) {
            return piece;
        }
        List<BlockPos> points = new ArrayList<>(piece.points());
        BlockPos head = points.getFirst();
        BlockPos tail = points.get(points.size() - 1);
        Pattern pattern = piece.pattern();
        if (refusal.contains("water") && pattern.wayLimits().gradeRun() > 0) {
            int water = Integer.MIN_VALUE;
            for (BlockPos point : piece.ground()) {
                Cell cell = new Cell(point.getX(), point.getZ());
                for (int dx = -piece.width() / 2; dx <= piece.width() / 2; dx++) {
                    for (int dz = -piece.width() / 2; dz <= piece.width() / 2; dz++) {
                        var terrain = district.terrainAt(level, new Cell(cell.x() + dx, cell.z() + dz));
                        if (terrain.wet()) {
                            water = Math.max(water, terrain.top());
                        }
                    }
                }
            }
            if (refusal.contains("water_depth") || refusal.contains("water_crossing")) {
                if (bridge != null && horizontal(head, tail) >= bridge.wayLimits().minimum()) {
                    pattern = bridge;
                    points = new ArrayList<>(List.of(head, tail));
                }
            }
            if (water != Integer.MIN_VALUE) {
                int deck = Math.max(water + 3, Math.max(head.getY(), tail.getY()));
                points.replaceAll(point -> point.atY(deck));
            }
        } else if (refusal.contains("grade") && pattern.wayLimits().gradeRun() > 0) {
            int middle = (head.getY() + tail.getY()) / 2;
            points.replaceAll(point -> point.atY(middle));
        } else if (refusal.contains("landing") && pattern.wayLimits().landing() > 0) {
            int dx = Integer.signum(tail.getX() - head.getX());
            int dz = Integer.signum(tail.getZ() - head.getZ());
            points.set(0, head.offset(-dx * 2, 0, -dz * 2));
            points.set(points.size() - 1, tail.offset(dx * 2, 0, dz * 2));
        } else if (refusal.contains("length")) {
            return constrained(level, district, piece);
        } else if (refusal.contains("bend") && horizontal(head, tail) >= pattern.wayLimits().minimum()) {
            points = new ArrayList<>(List.of(head, tail));
        }
        return new Piece(pattern, List.copyOf(points), piece.ground(), piece.owned(), piece.key(),
            piece.width(), piece.knobs(), piece.crossings());
    }

    private static double pathLength(List<BlockPos> points) {
        double length = 0;
        for (int i = 1; i < points.size(); i++) {
            length += horizontal(points.get(i - 1), points.get(i));
        }
        return length;
    }

    private static double horizontal(BlockPos a, BlockPos b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    /**
     * A wall's corners: the line's, eased until every stretch is long enough. A slightly over-square bend may be
     * rounded to a nearby point on the line, but a real bend must not disappear: the wall is split there instead.
     */
    private static List<Integer> walled(List<Cell> line, int lo, int hi, int width, int margin) {
        List<Integer> kept = new ArrayList<>(corners(line, lo, hi, 2.0));
        int shortest = Math.max(3, Math.min(9, width)) + margin;
        boolean changed = true;
        while (changed && kept.size() > 2) {
            changed = false;
            int worst = -1;
            double worstLength = Double.MAX_VALUE;
            for (int k = 0; k + 1 < kept.size(); k++) {
                double length = Math.hypot(line.get(kept.get(k + 1)).x() - line.get(kept.get(k)).x(),
                    line.get(kept.get(k + 1)).z() - line.get(kept.get(k)).z());
                if (Math.round(length) < shortest && length < worstLength) {
                    worst = k;
                    worstLength = length;
                }
            }
            if (worst >= 0) {
                // Drop the stretch's inner corner; a stretch at an end loses its corner on the inside.
                int drop = worst == 0 ? 1 : worst + 1 == kept.size() - 1 ? worst : worst + 1;
                if (drop > 0 && drop < kept.size() - 1) {
                    kept.remove(drop);
                    changed = true;
                }
            }
        }
        // Even two endpoints may be too close: there is no inner corner left to remove.
        if (kept.size() < 2 || (kept.size() == 2
                && Math.round(Math.hypot(line.get(kept.get(kept.size() - 1)).x() - line.get(kept.getFirst()).x(),
                    line.get(kept.get(kept.size() - 1)).z() - line.get(kept.getFirst()).z())) < shortest)) {
            return List.of();
        }
        // Thinning and simplifying a painted right angle can put it a block on the wrong side of square.
        // Try the nearest line cells, without shortening either run or cutting across the paint.
        for (int k = 1; k + 1 < kept.size(); k++) {
            int before = kept.get(k - 1);
            int here = kept.get(k);
            int after = kept.get(k + 1);
            if (!turnsBack(line, before, here, after)) {
                continue;
            }
            for (int offset : new int[]{-1, 1, -2, 2}) {
                int at = here + offset;
                if (at > before && at < after && !turnsBack(line, before, at, after)
                        && wallLength(line, before, at) >= shortest && wallLength(line, at, after) >= shortest) {
                    kept.set(k, at);
                    break;
                }
            }
        }
        return kept;
    }

    private static long wallLength(List<Cell> line, int from, int to) {
        Cell a = line.get(from);
        Cell b = line.get(to);
        return Math.round(Math.hypot(b.x() - a.x(), b.z() - a.z()));
    }

    private static boolean turnsBack(List<Cell> line, int from, int turn, int to) {
        Cell a = line.get(from);
        Cell b = line.get(turn);
        Cell c = line.get(to);
        return (long) (b.x() - a.x()) * (c.x() - b.x()) + (long) (b.z() - a.z()) * (c.z() - b.z()) < 0;
    }

    private static List<Integer> corners(List<Cell> line, int lo, int hi) {
        return corners(line, lo, hi, 1.0);
    }

    private static List<Integer> corners(List<Cell> line, int lo, int hi, double tolerance) {
        List<Cell> kept = DistrictStrands.simplify(line.subList(lo, hi + 1), tolerance);
        List<Integer> indices = new ArrayList<>();
        int at = lo;
        for (Cell cell : kept) {
            while (!line.get(at).equals(cell)) {
                at++;
            }
            indices.add(at);
        }
        return indices;
    }

    private static Piece piece(ServerLevel level, District district, Pattern pattern, Strand strand, int[] ground,
            int[] surface, boolean[] wet, int[] owner, int a, int b, List<Integer> corners, CompoundTag knobs) {
        return piece(level, district, pattern, strand, ground, surface, wet, owner, a, b, corners, knobs,
            ground[corners.getFirst()], ground[corners.get(corners.size() - 1)]);
    }

    private static Piece piece(ServerLevel level, District district, Pattern pattern, Strand strand, int[] ground,
            int[] surface, boolean[] wet, int[] owner, int a, int b, List<Integer> corners, CompoundTag knobs,
            int head, int tail) {
        List<Cell> line = strand.line();
        List<BlockPos> points = corners.stream().map(i -> new BlockPos(line.get(i).x(),
            i.equals(corners.getFirst()) ? head : i.equals(corners.get(corners.size() - 1)) ? tail : ground[i], line.get(i).z()))
            .toList();
        Set<Cell> owned = new HashSet<>();
        List<BlockPos> feet = new ArrayList<>();
        List<Cell> cells = new ArrayList<>(strand.owned());
        cells.sort(Cell::compareTo);
        for (int c = 0; c < cells.size(); c++) {
            if (owner[c] < a || owner[c] > b) {
                continue;
            }
            Cell cell = cells.get(c);
            owned.add(cell);
            feet.add(district.stance(level, cell));
        }
        // The first cell is where the work starts: the drawn line's first cell, when it is the piece's own.
        Cell start = line.get(a);
        feet.sort((one, other) -> Integer.compare(new Cell(one.getX(), one.getZ()).distance(start),
            new Cell(other.getX(), other.getZ()).distance(start)));
        String key = "strand:" + pattern.id() + ":" + line.get(a).x() + ":" + line.get(a).z() + ":"
            + line.get(b).x() + ":" + line.get(b).z();
        return new Piece(pattern, points, feet, owned, key, strand.width(), knobs, Set.of());
    }

    /** Which cell of the line each owned cell, in sorted order, is nearest through the band. */
    private static int[] owners(Strand strand) {
        Map<Cell, Integer> index = new HashMap<>();
        var queue = new ArrayDeque<Cell>();
        for (int i = 0; i < strand.line().size(); i++) {
            Cell cell = strand.line().get(i);
            if (index.putIfAbsent(cell, i) == null) {
                queue.add(cell);
            }
        }
        while (!queue.isEmpty()) {
            Cell at = queue.remove();
            for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                Cell next = at.move(side);
                if (strand.owned().contains(next) && index.putIfAbsent(next, index.get(at)) == null) {
                    queue.add(next);
                }
            }
        }
        List<Cell> cells = new ArrayList<>(strand.owned());
        cells.sort(Cell::compareTo);
        int[] owner = new int[cells.size()];
        for (int c = 0; c < cells.size(); c++) {
            Cell cell = cells.get(c);
            Integer found = index.get(cell);
            if (found == null) {
                int best = 0;
                for (int i = 1; i < strand.line().size(); i++) {
                    if (strand.line().get(i).distance(cell) < strand.line().get(best).distance(cell)) {
                        best = i;
                    }
                }
                found = best;
            }
            owner[c] = found;
        }
        return owner;
    }

    /**
     * Where each drawn cell is stood on: over the highest block the drawing leaves there that is not a post, a lamp or
     * a rail along its edge; the ground as it was where the drawing leaves nothing.
     */
    static List<BlockPos> standing(ServerLevel level, Rounds.Once.Drafted draft, List<BlockPos> ground) {
        Map<Cell, Integer> tops = new HashMap<>();
        for (var block : draft.blueprint().blocks()) {
            BlockState state = block.state();
            if (state.isAir() || state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS)
                    || state.getBlock() instanceof LanternBlock || state.getCollisionShape(level, BlockPos.ZERO).isEmpty()) {
                continue;
            }
            BlockPos at = block.offset().offset(draft.corner());
            tops.merge(new Cell(at.getX(), at.getZ()), at.getY(), Math::max);
        }
        List<BlockPos> result = new ArrayList<>();
        Set<Cell> seen = new HashSet<>();
        for (BlockPos at : ground) {
            Cell cell = new Cell(at.getX(), at.getZ());
            if (seen.add(cell)) {
                Integer top = tops.get(cell);
                result.add(top == null ? at : at.atY(top + 1));
            }
        }
        return result;
    }

    /**
     * Which piece each column about the band falls to: the piece whose cells are nearest. A piece of the kind's own
     * pattern builds only on its own columns, so neighbouring pieces do not bury each other's paving or spill their
     * banks into a bridge's gap; a bridge keeps its approaches. No piece builds on the lots of districts beside it.
     */
    static Map<Cell, String> shares(List<Piece> pieces) {
        Map<Cell, String> owner = new HashMap<>();
        var queue = new ArrayDeque<Cell>();
        Map<Cell, Integer> distance = new HashMap<>();
        for (Piece piece : pieces) {
            for (Cell cell : piece.owned()) {
                if (owner.putIfAbsent(cell, piece.key()) == null) {
                    distance.put(cell, 0);
                    queue.add(cell);
                }
            }
        }
        while (!queue.isEmpty()) {
            Cell at = queue.remove();
            int further = distance.get(at) + 1;
            if (further > REACH) {
                continue;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Cell next = new Cell(at.x() + dx, at.z() + dz);
                    if (owner.putIfAbsent(next, owner.get(at)) == null) {
                        distance.put(next, further);
                        queue.add(next);
                    }
                }
            }
        }
        return owner;
    }

    static Set<Cell> keepOut(Colony colony, District district, DistrictKind kind, Piece piece,
            Map<Cell, String> shares) {
        Set<Cell> result = new HashSet<>();
        if (piece.pattern().id().equals(resolve(kind, way(kind)).id())) {
            shares.forEach((cell, key) -> {
                if (!key.equals(piece.key())) {
                    result.add(cell);
                }
            });
        }
        // A district's streets keep off its own lots and the lanes drawn separately too.
        district.plan().lots().forEach(lot -> lot.rect().cells().forEach(result::add));
        if (separateLanes(kind)) {
            result.addAll(district.plan().connections());
        }
        for (District other : Districts.all(colony)) {
            if (!other.id().equals(district.id()) && other.dimension().equals(district.dimension())) {
                other.plan().lots().forEach(lot -> lot.rect().cells().forEach(result::add));
                // Another district's way is paved by that district; this one meets it at its edge.
                result.addAll(other.plan().roads());
            }
        }
        result.removeAll(piece.owned());
        return result;
    }

    /** The drawing without the blocks that fall outside where it may build. */
    static Rounds.Once.Drafted clip(ServerLevel level, Rounds.Once.Drafted draft, Set<Cell> band, Set<Cell> allowed,
            Set<Cell> keepOut, int floor, District district) {
        var blueprint = draft.blueprint();
        var kept = blueprint.blocks().stream().filter(block -> {
            BlockPos at = block.offset().offset(draft.corner());
            Cell cell = new Cell(at.getX(), at.getZ());
            if (!allowed.contains(cell) || keepOut.contains(cell)) {
                return false;
            }
            if (band.contains(cell) || district.terrain().containsKey(cell) && at.getY() >= district.terrain().get(cell).top()) {
                return true;
            }
            if (!level.isLoaded(at)) {
                return false;
            }
            // Off its own band, a way builds around what already stands there rather than through it, and above
            // its own floor keeps a step clear of it.
            if (!SiteGround.replaceable(level, at, true)) {
                return false;
            }
            if (at.getY() >= floor) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos beside = at.offset(dx, 0, dz);
                        if (!band.contains(new Cell(beside.getX(), beside.getZ())) && level.isLoaded(beside)
                                && !SiteGround.replaceable(level, beside, true)) {
                            return false;
                        }
                    }
                }
            }
            return true;
        }).toList();
        if (kept.size() == blueprint.blocks().size()) {
            return draft;
        }
        return new Rounds.Once.Drafted(new Blueprint(blueprint.id(), blueprint.name(), kept, blueprint.unloaded(),
            blueprint.joints(), blueprint.volume(), blueprint.createdGameTime(), blueprint.confirmed(),
            blueprint.missing()), draft.corner(), draft.marks());
    }
}

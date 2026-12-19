package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.work.api.Joint;
import io.github.izakyl.folkways.core.work.api.SchematicPrinter;
import io.github.izakyl.folkways.core.work.api.StructureCompat;
import io.github.izakyl.folkways.core.world.api.Reach;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/**
 * The order a build goes up in, worked out once from the whole target: every piece of work outward from one plane,
 * up from it layer by layer above and down from it layer by layer below, after only what it stands on.
 *
 * <p>Layer order is a preference, not a prerequisite. A piece waits only for what physically holds it up: a block
 * it hangs from, the block under sand, the walls water would run out through, or the things on a block cleared
 * before it. Independent work remains available when a preferred earlier piece cannot be done.
 * Nothing waits for room to stand in or a way to walk, so no piece is ever refused for want of them: those are for
 * the work to find when it is done.
 */
final class Layering {

    enum Kind {
        LAY,
        CARVE,
        STRIP,
        DRAIN,
        JOIN,
        SCAFFOLD,
        SOAK
    }

    record Work(int id, Kind kind, BlockPos focus, Optional<Step> step, Optional<Joint> joint, boolean up, int band,
            long key, List<BlockPos> stances) {
    }

    record Plan(int plane, List<Work> works, Map<Integer, Set<Integer>> after, Map<BlockPos, BuildRefusal> refused,
            int held, int led, int broken) {

        /**
         * How many pieces stand before each, on the longest line of waiting that leads to it. Every wait runs from a
         * lower key to a higher one, so the works in key order are already in an order they can be done in.
         */
        Map<Integer, Integer> waves() {
            Map<Integer, Integer> wave = new HashMap<>();
            for (Work work : works) {
                int deepest = 0;
                for (int before : after.getOrDefault(work.id(), Set.of())) {
                    deepest = Math.max(deepest, wave.getOrDefault(before, 0) + 1);
                }
                wave.put(work.id(), deepest);
            }
            return wave;
        }
    }

    private static final int REACH = 2;
    private static final int MOST_FLOODED = 1 << 21;
    // Heights this close to the nearest one to home count as the same way in.
    private static final int HOME_SLACK = 3;
    static final int MOST_CARVED = 32;
    static final int CARVE_SPAN = 8;
    private static final int MOST_DRAINED = 256;
    private static final long HOP = 1L;
    private static final int BAND_SHIFT = 20;
    private static final int STANCE_SPAN = 2;
    private static final int STANCE_DROP = 4;
    private static final int MOST_STANCES = 12;
    // Prefer stances that remain usable across a few nearby changes in the suggested construction order.
    private static final int STANCE_SLACK = 4;

    private final LevelReader level;
    private final BuildTarget target;
    private final List<Draft> drafts = new ArrayList<>();
    private final Map<BlockPos, Integer> owner = new HashMap<>();
    private final Map<BlockPos, Integer> cleared = new HashMap<>();
    private final Map<BlockPos, BuildRefusal> refused = new LinkedHashMap<>();
    private final Map<Integer, Set<Integer>> hard = new HashMap<>();
    private final Set<BlockPos> latched;
    // The height residents come from: that of the colony's nearest other holding, when it has one.
    private final OptionalInt home;
    private final Map<BlockPos, Long> changedAt = new HashMap<>();
    private final Map<BlockPos, BlockState> changedTo = new HashMap<>();

    private Layering(LevelReader level, BuildTarget target, Set<BlockPos> latched, OptionalInt home) {
        this.level = level;
        this.target = target;
        this.latched = latched;
        this.home = home;
    }

    private static final class Draft {
        final int id;
        final Kind kind;
        final BlockPos focus;
        @Nullable
        final Step step;
        @Nullable
        final Joint joint;
        boolean dropped;

        Draft(int id, Kind kind, BlockPos focus, @Nullable Step step, @Nullable Joint joint) {
            this.id = id;
            this.kind = kind;
            this.focus = focus;
            this.step = step;
            this.joint = joint;
        }

        Map<BlockPos, BlockState> after() {
            return step == null ? Map.of() : step.after();
        }
    }

    static Plan of(LevelReader level, BuildTarget target) {
        return of(level, target, Set.of());
    }

    /** Plans what is left of the target: every cell not met yet, and not one of {@code latched}, met once already. */
    static Plan of(LevelReader level, BuildTarget target, Set<BlockPos> latched) {
        return of(level, target, latched, OptionalInt.empty());
    }

    static Plan of(LevelReader level, BuildTarget target, Set<BlockPos> latched, OptionalInt home) {
        return new Layering(level, target, latched, home).plan();
    }

    static List<Step> carves(LevelReader level, BuildTarget target, Set<BlockPos> met) {
        Layering layering = new Layering(level, target, met, OptionalInt.empty());
        List<BlockPos> pending = layering.pending();
        Set<BlockPos> open = new HashSet<>(pending);
        for (BlockPos cell : pending) {
            if (!layering.owner.containsKey(cell) && !layering.cleared.containsKey(cell)
                && Carving.cell(level, target, cell)) {
                layering.carve(cell, open);
            }
        }
        return layering.live().stream().map(draft -> draft.step).toList();
    }

    static Planning planning(LevelReader level, BuildTarget target, Set<BlockPos> met, OptionalInt home) {
        return new Layering(level, target, met, home).new Planning();
    }

    private Plan plan() {
        Planning planning = new Planning();
        while (!planning.advance()) {
            // Synchronous callers use the same stages as the tick-driven order opener.
        }
        return planning.result();
    }

    final class Planning {
        private final List<BlockPos> pending = pending();
        private final Set<BlockPos> open = new HashSet<>(pending);
        private final Sketch done = new Sketch(level);
        private final Map<Integer, Long> keys = new HashMap<>();
        private final List<Work> works = new ArrayList<>();
        private Map<Integer, Set<Integer>> after = Map.of();
        private boolean replacementsPlanned;
        private int phase;
        private int index;
        private int plane;
        private Opening opening;
        private int held;
        private int broken;
        private Plan result;
        boolean advance() {
            long until = System.nanoTime() + 8_000_000L;
            switch (phase) {
                case 0 -> {
                    if (!replacementsPlanned) {
                        // Clear every replacement part before a multi-cell shot can claim its footprint.
                        for (BlockPos cell : pending) {
                            if (!owner.containsKey(cell) && !cleared.containsKey(cell)
                                && Carving.replacement(level, target, cell)) {
                                carve(cell, open);
                            }
                        }
                        replacementsPlanned = true;
                    }
                    while (index < pending.size() && System.nanoTime() < until) {
                        int end = Math.min(index + 8, pending.size());
                        lay(pending.subList(index, end), open);
                        index = end;
                    }
                    if (index < pending.size()) {
                        return false;
                    }
                    for (Draft draft : live()) {
                        if (draft.kind == Kind.LAY) {
                            draft.after().keySet().forEach(cell -> {
                                Integer before = cleared.get(cell);
                                if (before != null) {
                                    Layering.this.wait(draft.id, before);
                                }
                            });
                        }
                    }
                    finishLay(pending);
                    joints();
                    live().forEach(draft -> done.drawAll(draft.after()));
                }
                case 1 -> {
                    while (index < drafts.size() && System.nanoTime() < until) {
                        Draft draft = drafts.get(index++);
                        switch (draft.kind) {
                            case LAY -> held(draft, done);
                            case CARVE -> {
                                held(draft, done);
                                cleared(draft);
                            }
                            case STRIP -> cleared(draft);
                            case DRAIN -> drained(draft);
                            case JOIN, SCAFFOLD, SOAK -> { }
                        }
                        if (!draft.dropped && (draft.kind == Kind.SOAK || wet(target.wanted(draft.focus)))) {
                            walledIn(draft);
                        }
                    }
                    if (index < drafts.size()) {
                        return false;
                    }
                }
                case 2 -> {
                    opening = opening();
                    plane = opening.plane();
                }
                case 3 -> {
                    broken = spread(opening, keys);
                    after = new HashMap<>();
                    held = 0;
                    for (Map.Entry<Integer, Set<Integer>> edges : hard.entrySet()) {
                        if (keys.containsKey(edges.getKey())) {
                            for (int before : edges.getValue()) {
                                // spread resolves mutually dependent structures by choosing an order. Keep that order
                                // in
                                // the executable graph too: copying a backward edge would recreate the cycle it broke.
                                if (keys.containsKey(before) && keys.get(before) < keys.get(edges.getKey())) {
                                    after.computeIfAbsent(edges.getKey(), id -> new LinkedHashSet<>()).add(before);
                                    held++;
                                }
                            }
                        }
                    }
                    for (Draft draft : live()) {
                        long key = keys.get(draft.id);
                        draft.after().forEach((cell, state) -> {
                            changedAt.merge(cell, key, Math::min);
                            changedTo.put(cell, state);
                        });
                    }
                }
                case 4 -> {
                    while (index < drafts.size() && System.nanoTime() < until) {
                        Draft draft = drafts.get(index++);
                        if (!draft.dropped) {
                            long key = keys.get(draft.id);
                            works.add(new Work(draft.id, draft.kind, draft.focus, Optional.ofNullable(draft.step),
                                Optional.ofNullable(draft.joint), draft.focus.getY() >= plane, band(draft, plane), key,
                                stances(draft, key)));
                        }
                    }
                    if (index < drafts.size()) {
                        return false;
                    }
                    works.sort(Comparator.comparingLong(Work::key).thenComparingInt(Work::id));
                    result = new Plan(plane, List.copyOf(works), after, Map.copyOf(refused), held, 0, broken);
                    return true;
                }
                default -> throw new IllegalStateException("planning already completed");
            }
            phase++;
            index = 0;
            return false;
        }
        String stage() {
            return "layering:" + phase + ":" + index;
        }
        Plan result() {
            return result;
        }
    }

    private List<Draft> live() {
        return drafts.stream().filter(draft -> !draft.dropped).toList();
    }

    private List<BlockPos> pending() {
        List<BlockPos> pending = new ArrayList<>();
        target.unloaded().forEach(cell -> refused.put(cell, BuildRefusal.UNKNOWN_BLOCK));
        for (Map.Entry<BlockPos, BlockState> cell : target.cells().entrySet()) {
            BlockPos pos = cell.getKey();
            if (!level.hasChunkAt(pos)) {
                refused.put(pos, BuildRefusal.CELL_NOT_LOADED);
            } else if (!latched.contains(pos) && !target.satisfied(level, pos)) {
                pending.add(pos);
            }
        }
        pending.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingInt(BlockPos::getX)
            .thenComparingInt(BlockPos::getZ));
        return pending;
    }

    private void lay(List<BlockPos> pending, Set<BlockPos> open) {
        for (BlockPos cell : pending) {
            if (owner.containsKey(cell) || refused.containsKey(cell)) {
                continue;
            }
            BlockState goal = target.wanted(cell);
            BlockState standing = level.getBlockState(cell);
            if (Carving.cell(level, target, cell) && !cleared.containsKey(cell)) {
                carve(cell, open);
                if (!cleared.containsKey(cell)) {
                    continue;
                }
            }
            if (goal.isAir() && standing.liquid()) {
                drain(cell, standing.getFluidState().getType(), open);
            } else if (goal.isAir()) {
                if (unbreakable(Set.of(cell))) {
                    refused.put(cell, BuildRefusal.NO_WAY_TO_BUILD);
                } else {
                    add(Kind.STRIP, cell, Step.strip(level, cell, latched::contains), null);
                }
            } else {
                // A part another shot makes is laid with that shot, met here or later from its own cell.
                Optional<SchematicPrinter.Launch> launch = target.launch(cell);
                if (launch.isEmpty()) {
                    continue;
                }
                Footprint print = target.footprint(launch.get());
                Footprint remaining = Step.remaining(print, latched).orElseThrow();
                if (unlayable(launch.get()) || unbreakable(remaining.cells().keySet())) {
                    refused.put(cell, BuildRefusal.NO_WAY_TO_BUILD);
                } else {
                    Sketch empty = new Sketch(level);
                    cleared.keySet().forEach(part -> empty.draw(part, Blocks.AIR.defaultBlockState()));
                    laid(cell, Step.lay(empty, print, latched::contains));
                }
            }
        }
    }

    private void finishLay(List<BlockPos> pending) {
        // A part whose shot is done or refused is never aimed at by itself: the cannon would not either.
        for (BlockPos cell : pending) {
            if (!owner.containsKey(cell) && !refused.containsKey(cell)) {
                refused.put(cell, BuildRefusal.NO_WAY_TO_BUILD);
            }
        }
    }

    // One horizontal slice avoids contracting vertical support dependencies into the same piece.
    private void carve(BlockPos seed, Set<BlockPos> pending) {
        Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        Map<BlockPos, BlockState> after = new LinkedHashMap<>();
        Set<BlockPos> seen = new HashSet<>();
        Set<ItemSpec> materials = new HashSet<>();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        open.add(seed);
        while (!open.isEmpty() && after.size() < MOST_CARVED) {
            BlockPos cell = open.remove();
            if (!seen.add(cell) || !pending.contains(cell) || owner.containsKey(cell) || refused.containsKey(cell)
                || cell.getY() != seed.getY() || Math.floorDiv(cell.getX(), CARVE_SPAN) != Math.floorDiv(seed.getX(),
                    CARVE_SPAN)
                || Math.floorDiv(cell.getZ(), CARVE_SPAN) != Math.floorDiv(seed.getZ(), CARVE_SPAN)
                || cleared.containsKey(cell) || !Carving.cell(level, target, cell)) {
                continue;
            }
            BlockState goal = Carving.replacement(level, target, cell)
                ? Blocks.AIR.defaultBlockState() : target.wanted(cell);
            Step step = Step.lay(level, new Footprint(cell, Map.of(cell, goal)), latched::contains);
            Map<BlockPos, BlockState> proposed = new LinkedHashMap<>(after);
            proposed.putAll(step.after());
            try {
                Carving.Quote quote = Carving.quote(level, step.after(), target::dataAt);
                Set<ItemSpec> with = new HashSet<>(materials);
                quote.needs().forEach(need -> with.add(need.spec()));
                quote.leaves().forEach(amount -> with.add(amount.spec()));
                long slots = with.stream().mapToLong(material -> {
                    int stack = Goods.display(material).getMaxStackSize();
                    return (proposed.size() + stack - 1L) / stack;
                }).sum();
                int minX = proposed.keySet().stream().mapToInt(BlockPos::getX).min().orElse(cell.getX());
                int maxX = proposed.keySet().stream().mapToInt(BlockPos::getX).max().orElse(cell.getX());
                int minZ = proposed.keySet().stream().mapToInt(BlockPos::getZ).min().orElse(cell.getZ());
                int maxZ = proposed.keySet().stream().mapToInt(BlockPos::getZ).max().orElse(cell.getZ());
                int minY = proposed.keySet().stream().mapToInt(BlockPos::getY).min().orElse(cell.getY());
                int maxY = proposed.keySet().stream().mapToInt(BlockPos::getY).max().orElse(cell.getY());
                // Two of the six turn slots remain available for scaffolds and incidental drops.
                if (proposed.size() > MOST_CARVED || slots > 4 || maxX - minX >= CARVE_SPAN || maxZ - minZ >= CARVE_SPAN
                    || maxY - minY >= 4 || unbreakable(step.after().keySet())) {
                    if (after.isEmpty()) {
                        refused.put(cell, BuildRefusal.NO_WAY_TO_BUILD);
                    }
                    continue;
                }
                materials = with;
            } catch (StructureCompat.Failure invalid) {
                refused.put(cell, BuildRefusal.NO_WAY_TO_BUILD);
                continue;
            }
            step.before().forEach(before::putIfAbsent);
            after.putAll(step.after());
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx != 0 || dz != 0) {
                        open.add(cell.offset(dx, 0, dz));
                    }
                }
            }
        }
        if (!after.isEmpty()) {
            double x = after.keySet().stream().mapToInt(BlockPos::getX).average().orElse(seed.getX());
            double z = after.keySet().stream().mapToInt(BlockPos::getZ).average().orElse(seed.getZ());
            BlockPos middle = after.keySet().stream().min(Comparator.comparingDouble(cell ->
                Math.pow(cell.getX() - x, 2) + Math.pow(cell.getZ() - z, 2))).orElse(seed);
            Draft carve = add(Kind.CARVE, middle, new Step(BuildJob.Kind.CARVE, middle, before, after), null);
            after.keySet().forEach(cell -> {
                if (Carving.replacement(level, target, cell)) {
                    cleared.put(cell, carve.id);
                    owner.remove(cell);
                }
            });
        }
    }

    /**
     * A block the target wants waterlogged takes in the water it is laid into, as one placed by hand would. Where no
     * water stands it is laid dry, the cannon's way, and a bucket let into it after.
     */
    private void laid(BlockPos cell, Step step) {
        Set<BlockPos> dry = new LinkedHashSet<>();
        step.after().forEach((part, state) -> {
            if (Step.soaked(state) && level.getFluidState(part).getType() != Fluids.WATER) {
                dry.add(part);
            }
        });
        Draft lay = add(Kind.LAY, cell, dry.isEmpty() ? step : step.dried(dry), null);
        for (BlockPos part : dry) {
            wait(add(Kind.SOAK, part, Step.soak(part, step.after().get(part)), null).id, lay.id);
        }
    }

    private boolean unlayable(SchematicPrinter.Launch launch) {
        return level instanceof net.minecraft.server.level.ServerLevel server
            ? target.costs(server, launch, latched).isEmpty()
            : BuildJob.quoted(launch, target::wanted).isEmpty();
    }

    /**
     * Fluid is let out a layer at a time: all of it on one level that the blueprint wants open and that runs
     * together. Fluid running in from outside what the blueprint clears, beside or above, would only run back.
     */
    private void drain(BlockPos start, Fluid fluid, Set<BlockPos> pending) {
        Map<BlockPos, BlockState> layer = new LinkedHashMap<>();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        open.add(start);
        layer.put(start, level.getBlockState(start));
        while (!open.isEmpty()) {
            BlockPos cell = open.remove();
            for (Direction direction : Direction.values()) {
                if (direction == Direction.DOWN) {
                    continue;
                }
                BlockPos next = cell.relative(direction);
                BlockState state = level.getBlockState(next);
                if (layer.containsKey(next) || !state.getFluidState().getType().isSame(fluid)) {
                    continue;
                }
                boolean sameLayer = direction != Direction.UP;
                boolean cleared = pending.contains(next) && target.wanted(next).isAir();
                if (sameLayer && cleared && !owner.containsKey(next) && layer.size() < MOST_DRAINED) {
                    layer.put(next, state);
                    open.add(next);
                } else if (!cleared && !seals(next, direction)) {
                    layer.keySet().forEach(cellOf -> refused.put(cellOf, BuildRefusal.NO_WAY_TO_BUILD));
                    return;
                }
            }
        }
        add(Kind.DRAIN, start, Step.drain(start, layer), null);
    }

    private void joints() {
        for (Joint joint : target.joints()) {
            Draft join = add(Kind.JOIN, joint.from(), null, joint);
            for (BlockPos end : List.of(joint.from(), joint.to())) {
                Integer laid = owner.get(end);
                if (laid != null && laid != join.id) {
                    wait(join.id, laid);
                }
            }
        }
    }

    private Draft add(Kind kind, BlockPos focus, @Nullable Step step, @Nullable Joint joint) {
        Draft draft = new Draft(drafts.size(), kind, focus.immutable(), step, joint);
        drafts.add(draft);
        if (step != null) {
            step.after().keySet().forEach(cell -> owner.putIfAbsent(cell.immutable(), draft.id));
        }
        return draft;
    }

    private void wait(int id, int before) {
        hard.computeIfAbsent(id, key -> new LinkedHashSet<>()).add(before);
    }

    // What the piece leans on once all is built: every neighbour it would not stay without, taken away alone. It
    // goes after those, so it is never placed in the air when it need not be.
    private void held(Draft draft, Sketch done) {
        for (Map.Entry<BlockPos, BlockState> part : draft.after().entrySet()) {
            BlockState state = part.getValue();
            if (state.isAir() || state.liquid()) {
                continue;
            }
            BlockPos at = part.getKey();
            // The cannon places what would not stay as readily as what would: holding up only orders the work.
            for (Direction direction : Direction.values()) {
                BlockPos next = at.relative(direction);
                Integer by = owner.get(next);
                if (by == null || by == draft.id || drafts.get(by).kind != Kind.LAY
                    && drafts.get(by).kind != Kind.CARVE) {
                    continue;
                }
                BlockState was = done.lift(next);
                boolean leans = !BuildPlanner.stays(done, at, state);
                done.restore(next, was);
                if (leans) {
                    wait(draft.id, by);
                }
            }
        }
    }

    // What hangs on a cell cleared goes first, as it would drop when the cell does.
    private void cleared(Draft draft) {
        Sketch without = new Sketch(level);
        without.drawAll(draft.after());
        for (BlockPos part : draft.after().keySet()) {
            for (Direction direction : Direction.values()) {
                BlockPos next = part.relative(direction);
                Integer by = owner.get(next);
                if (by == null || by == draft.id) {
                    continue;
                }
                BlockState state = level.getBlockState(next);
                if ((drafts.get(by).kind == Kind.LAY || drafts.get(by).kind == Kind.CARVE)
                    && !state.getFluidState().isEmpty()
                        && seals(next, direction)) {
                    wait(draft.id, by);
                    continue;
                }
                if (drafts.get(by).kind != Kind.STRIP && drafts.get(by).kind != Kind.CARVE) {
                    continue;
                }
                if (!state.isAir() && !state.liquid() && BuildPlanner.stays(level, next, state)
                    && !BuildPlanner.stays(without, next, state)) {
                    wait(draft.id, by);
                }
            }
        }
    }

    // A planned wall can hold back fluid that is outside the cells being drained.
    private boolean seals(BlockPos cell, Direction from) {
        if (!target.cells().containsKey(cell)) {
            return false;
        }
        BlockState wanted = target.wanted(cell);
        return wanted.getFluidState().isEmpty() && wanted.isFaceSturdy(level, cell, from.getOpposite());
    }

    // Fluid is let out from the top down, after any planned walls that hold it back.
    private void drained(Draft draft) {
        for (BlockPos cell : draft.after().keySet()) {
            Integer over = owner.get(cell.above());
            if (over != null && over != draft.id && drafts.get(over).kind == Kind.DRAIN) {
                wait(draft.id, over);
            }
            for (Direction direction : Direction.values()) {
                BlockPos next = cell.relative(direction);
                BlockState standing = level.getBlockState(next);
                if ((!standing.isAir() && standing.getFluidState().isEmpty()) || !seals(next, direction)) {
                    continue;
                }
                Integer wall = owner.get(next);
                if (wall == null || drafts.get(wall).dropped) {
                    draft.dropped = true;
                    draft.after().keySet().forEach(part -> refused.put(part, BuildRefusal.NO_WAY_TO_BUILD));
                } else if (wall != draft.id) {
                    wait(draft.id, wall);
                }
            }
        }
    }

    /** Water poured waits for the walls it would run out through, every one it would spill past. */
    private void walledIn(Draft draft) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        seen.add(draft.focus);
        open.add(draft.focus);
        while (!open.isEmpty() && seen.size() < MOST_DRAINED) {
            BlockPos at = open.remove();
            for (Direction direction : Direction.values()) {
                BlockPos next = at.relative(direction);
                if (direction == Direction.UP || !seen.add(next) || !target.cells().containsKey(next)) {
                    continue;
                }
                BlockState wanted = target.wanted(next);
                if (wet(wanted)) {
                    open.add(next);
                    continue;
                }
                Integer wall = owner.get(next);
                if (!wanted.isAir() && wall != null && wall != draft.id) {
                    wait(draft.id, wall);
                }
            }
        }
    }

    private record Opening(int plane, LongOpenHashSet outside) {
    }

    /**
     * The plane the build goes out from: the height a body stands at, on the ground the world has now and open to
     * the outside, where the most such places touch the work. That is where the work is come to, not where most of
     * it lies. Open is not the way in, though: a cave the work cuts through is open too. With a home height, only
     * the heights nearest it count, so a mine is begun from its mouth rather than from a cavern at its foot. Failing
     * any, the height of the work nearest home, or else its bottom.
     */
    private Opening opening() {
        BlockPos min = null;
        BlockPos max = null;
        for (BlockPos cell : owner.keySet()) {
            min = min == null ? cell : io.github.izakyl.folkways.core.build.BlockBounds.min(min, cell);
            max = max == null ? cell : io.github.izakyl.folkways.core.build.BlockBounds.max(max, cell);
        }
        if (min == null) {
            return new Opening(target.cells().keySet().stream().mapToInt(BlockPos::getY).min().orElse(0),
                new LongOpenHashSet());
        }
        int lowest = min.getY();
        int highest = max.getY();
        min = min.offset(-REACH, -REACH, -REACH);
        max = max.offset(REACH, REACH, REACH);
        long volume = (long) (max.getX() - min.getX() + 1) * (max.getY() - min.getY() + 1) * (max.getZ() - min.getZ() + 1);
        if (volume > MOST_FLOODED) {
            int plane = home.isPresent() ? net.minecraft.util.Mth.clamp(home.getAsInt(), lowest, highest) : lowest;
            return new Opening(plane, new LongOpenHashSet());
        }
        LongOpenHashSet outside = outside(min, max);
        TreeMap<Integer, Integer> come = new TreeMap<>();
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        outside.forEach(packed -> {
            BlockPos feet = BlockPos.of(packed);
            if (!outside.contains(feet.above().asLong()) || !floored(feet)) {
                return;
            }
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (owner.containsKey(probe.set(feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz))) {
                            come.merge(feet.getY(), 1, Integer::sum);
                            return;
                        }
                    }
                }
            }
        });
        int plane = home.isPresent() ? net.minecraft.util.Mth.clamp(home.getAsInt(), lowest, highest) : lowest;
        int most = 0;
        int nearest = home.isPresent() ? come.keySet().stream().mapToInt(y -> Math.abs(y - home.getAsInt())).min()
            .orElse(0) : 0;
        for (Map.Entry<Integer, Integer> height : come.entrySet()) {
            if (home.isPresent() && Math.abs(height.getKey() - home.getAsInt()) > nearest + HOME_SLACK) {
                continue;
            }
            if (height.getValue() > most) {
                most = height.getValue();
                plane = height.getKey();
            }
        }
        return new Opening(plane, outside);
    }

    private LongOpenHashSet outside(BlockPos min, BlockPos max) {
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue open = new LongArrayFIFOQueue();
        for (BlockPos cell : BlockPos.betweenClosed(min, max)) {
            boolean edge = cell.getX() == min.getX() || cell.getX() == max.getX() || cell.getY() == min.getY()
                || cell.getY() == max.getY() || cell.getZ() == min.getZ() || cell.getZ() == max.getZ();
            if (edge && open(cell) && seen.add(cell.asLong())) {
                open.enqueue(cell.asLong());
            }
        }
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        while (!open.isEmpty()) {
            BlockPos at = BlockPos.of(open.dequeueLong());
            for (Direction direction : Direction.values()) {
                next.setWithOffset(at, direction);
                if (next.getX() < min.getX() || next.getX() > max.getX() || next.getY() < min.getY()
                    || next.getY() > max.getY() || next.getZ() < min.getZ() || next.getZ() > max.getZ()) {
                    continue;
                }
                if (open(next) && seen.add(next.asLong())) {
                    open.enqueue(next.asLong());
                }
            }
        }
        return seen;
    }

    private boolean open(BlockPos cell) {
        BlockState state = level.getBlockState(cell);
        return state.getFluidState().isEmpty() && state.getCollisionShape(level, cell).isEmpty();
    }

    private boolean floored(BlockPos feet) {
        BlockPos floor = feet.below();
        return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
    }

    private static int band(Draft draft, int plane) {
        int y = draft.focus.getY();
        return y >= plane ? y - plane : plane - 1 - y;
    }

    /**
     * Gives each piece the one piece it goes out from, spreading through the work from where the plane is open to
     * the outside. A step out to the next layer starts that layer afresh; a step along a layer, or to a piece that
     * hangs back toward the plane (an eave under the ridge it hangs from), comes one after. So a wall goes up course
     * by course, a drift is dug from its mouth inward, and nothing is begun in the air.
     *
     * <p>A piece the spread meets before what holds it up waits for that, and is reached on from it: so it never
     * leads the way to its own support. Work the spread never meets (it touches nothing) starts on its own; a ring of
     * holding, which no world has, is broken where it stops the spread, and counted.
     */
    private int spread(Opening opening, Map<Integer, Long> keys) {
        int plane = opening.plane();
        List<Draft> live = live();
        Set<Integer> alive = new HashSet<>();
        live.forEach(draft -> alive.add(draft.id));
        Map<Integer, Integer> waiting = new HashMap<>();
        Map<Integer, List<Integer>> freeing = new HashMap<>();
        hard.forEach((id, befores) -> {
            if (alive.contains(id)) {
                for (int before : befores) {
                    if (alive.contains(before)) {
                        waiting.merge(id, 1, Integer::sum);
                        freeing.computeIfAbsent(before, key -> new ArrayList<>()).add(id);
                    }
                }
            }
        });
        Map<Integer, Long> reached = new HashMap<>();
        Map<Integer, Long> floor = new HashMap<>();
        java.util.PriorityQueue<long[]> open = new java.util.PriorityQueue<>(
            Comparator.<long[]>comparingLong(entry -> entry[0]).thenComparingLong(entry -> entry[1]));
        List<Draft> planed = live.stream().filter(draft -> band(draft, plane) == 0).toList();
        List<Draft> seeds = planed.stream().filter(draft -> touchesOutside(draft, opening.outside())).toList();
        for (Draft draft : seeds.isEmpty() ? planed : seeds) {
            reached.put(draft.id, 0L);
            open.add(new long[] {0L, draft.id});
        }
        Set<Integer> parked = new HashSet<>();
        // Work the spread never meets starts where it lies open to the outside, the nearest the plane first.
        List<Draft> byBand = new ArrayList<>(live);
        byBand.sort(Comparator.<Draft>comparingInt(draft -> touchesOutside(draft, opening.outside()) ? 0 : 1)
            .thenComparingInt(draft -> band(draft, plane)));
        int next = 0;
        int broken = 0;
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        while (keys.size() < live.size()) {
            if (open.isEmpty()) {
                Integer stuck = parked.stream().min(Comparator.comparingLong(id -> due(id, reached, floor))).orElse(null);
                if (stuck != null) {
                    broken += waiting.remove(stuck);
                    parked.remove(stuck);
                    open.add(new long[] {due(stuck, reached, floor), stuck});
                } else {
                    while (keys.containsKey(byBand.get(next).id)) {
                        next++;
                    }
                    Draft alone = byBand.get(next);
                    if (reached.containsKey(alone.id)) {
                        open.add(new long[] {due(alone.id, reached, floor), alone.id});
                        continue;
                    }
                    reached.put(alone.id, (long) band(alone, plane) << BAND_SHIFT);
                    open.add(new long[] {reached.get(alone.id), alone.id});
                }
                continue;
            }
            long[] at = open.remove();
            int id = (int) at[1];
            if (keys.containsKey(id) || at[0] != due(id, reached, floor)) {
                continue;
            }
            if (waiting.getOrDefault(id, 0) > 0) {
                parked.add(id);
                continue;
            }
            keys.put(id, at[0]);
            for (int held : freeing.getOrDefault(id, List.of())) {
                floor.merge(held, at[0] + HOP, Math::max);
                if (waiting.merge(held, -1, Integer::sum) == 0 && (parked.remove(held) || reached.containsKey(held))) {
                    open.add(new long[] {due(held, reached, floor), held});
                }
            }
            Draft here = drafts.get(id);
            int band = band(here, plane);
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        Integer by = owner.get(probe.set(here.focus.getX() + dx, here.focus.getY() + dy,
                            here.focus.getZ() + dz));
                        if (by == null || !alive.contains(by) || keys.containsKey(by)) {
                            continue;
                        }
                        int out = band(drafts.get(by), plane);
                        long key = out > band ? Math.max((long) out << BAND_SHIFT, at[0] + HOP) : at[0] + HOP;
                        Long known = reached.get(by);
                        if (known == null || key < known) {
                            reached.put(by, key);
                            if (!parked.contains(by)) {
                                open.add(new long[] {due(by, reached, floor), by});
                            }
                        }
                    }
                }
            }
        }
        return broken;
    }

    // When a piece comes up: once the spread has reached it, and not before all that holds it up.
    private static long due(int id, Map<Integer, Long> reached, Map<Integer, Long> floor) {
        Long spread = reached.get(id);
        Long held = floor.get(id);
        if (spread == null) {
            return held == null ? Long.MAX_VALUE / 2 : held;
        }
        return held == null ? spread : Math.max(spread, held);
    }

    private static boolean touchesOutside(Draft draft, LongOpenHashSet outside) {
        if (outside.contains(draft.focus.asLong())) {
            return true;
        }
        for (Direction direction : Direction.values()) {
            if (outside.contains(draft.focus.relative(direction).asLong())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Where a body may stand to do a piece, as the ground will be when the piece comes up: every piece before it
     * done, none after. Any cell in arm's reach counts, walls between or not. With none in reach, the nearest ground
     * under it counts: the piece is done from below, out of reach, rather than never. Scaffolds are only considered
     * while work is running, and do not affect the planned construction order or its stance estimates.
     */
    private List<BlockPos> stances(Draft draft, long key) {
        Set<BlockPos> own = draft.after().keySet();
        BlockPos focus = draft.focus;
        List<BlockPos> found = inReach(draft, key);
        // The pieces a few before and after it may be done or not when it comes up: where a body stands either way
        // is stood on first.
        List<BlockPos> sure = new ArrayList<>();
        for (BlockPos feet : found) {
            if (standsAt(feet, key - STANCE_SLACK * HOP) && standsAt(feet, key + STANCE_SLACK * HOP)) {
                sure.add(feet);
            }
        }
        if (!sure.isEmpty()) {
            found = sure;
        }
        if (found.isEmpty()) {
            found = SiteApproach.below(focus, feet -> !own.contains(feet) && standsAt(feet, key));
        }
        found.sort(Comparator.comparingDouble(feet -> feet.distSqr(focus)));
        return List.copyOf(found.subList(0, Math.min(MOST_STANCES, found.size())));
    }

    private List<BlockPos> inReach(Draft draft, long key) {
        Set<BlockPos> own = draft.after().keySet();
        BlockPos focus = draft.focus;
        List<BlockPos> found = new ArrayList<>();
        for (int dy = -STANCE_DROP; dy <= 1; dy++) {
            for (int dx = -STANCE_SPAN; dx <= STANCE_SPAN; dx++) {
                for (int dz = -STANCE_SPAN; dz <= STANCE_SPAN; dz++) {
                    BlockPos feet = focus.offset(dx, dy, dz);
                    if (!own.contains(feet) && Reach.withinReach(feet, focus) && standsAt(feet, key)) {
                        found.add(feet);
                    }
                }
            }
        }
        return found;
    }

    private boolean standsAt(BlockPos feet, long key) {
        return clear(feet, key) && clear(feet.above(), key) && floor(feet.below(), key);
    }

    private BlockState stateAt(BlockPos cell, long key) {
        Long at = changedAt.get(cell);
        return at != null && at < key ? changedTo.get(cell) : level.getBlockState(cell);
    }

    private boolean clear(BlockPos cell, long key) {
        BlockState state = stateAt(cell, key);
        return state.getCollisionShape(level, cell).isEmpty() && !state.getFluidState().is(FluidTags.LAVA);
    }

    private boolean floor(BlockPos cell, long key) {
        return stateAt(cell, key).isFaceSturdy(level, cell, Direction.UP);
    }

    private boolean unbreakable(Set<BlockPos> cells) {
        for (BlockPos cell : cells) {
            if (latched.contains(cell)) {
                continue;
            }
            for (Map.Entry<BlockPos, BlockState> part : Footprints.standing(level, cell).entrySet()) {
                if (latched.contains(part.getKey())) {
                    continue;
                }
                BlockState state = part.getValue();
                if (!state.isAir() && !state.liquid() && state.getDestroySpeed(level, part.getKey()) < 0.0F) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean wet(BlockState state) {
        return state.getBlock() instanceof LiquidBlock;
    }
}

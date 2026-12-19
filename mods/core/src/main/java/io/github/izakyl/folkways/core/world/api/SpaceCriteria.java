package io.github.izakyl.folkways.core.world.api;

import java.util.Collections;
import java.util.HashSet;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.function.Consumer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class SpaceCriteria {
    private SpaceCriteria() {
    }

    private static final long GEOMETRY = Interests.SOLID | Interests.PASSABLE;
    private static final long GRASS = Interests.register("space_grass", state -> state.is(Blocks.GRASS_BLOCK));
    private static final long WATER = Interests.register("space_water", state -> state.is(Blocks.WATER));
    private static final long BEES = Interests.register("space_bees",
        state -> state.is(Blocks.BEEHIVE) || state.is(Blocks.BEE_NEST));
    private static final long ACCESS = Interests.register("space_access", Survey::access);
    private static final long BARRIER = Interests.register("space_barrier",
        state -> state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS) || state.getBlock() instanceof FenceGateBlock);

    static List<BlockWatch.Handle> watch(ServerLevel level, RoomUses.Use use, Set<BlockPos> cells,
            Consumer<List<BlockWatch.Change>> listener) {
        Map<Long, Map<Long, long[]>> dependencies = new HashMap<>();
        boolean excavation = use.region().equals("excavation");
        for (BlockPos at : cells) {
            if (excavation) {
                add(dependencies, GEOMETRY, at.below(), at.above());
            }
            if (!excavation && cells.contains(at.below())) {
                continue;
            }
            BlockPos feet = excavation ? at : at.above();
            for (String criterion : use.criteria()) {
                switch (criterion) {
                    case "hydration", "farmland" -> add(dependencies, Interests.FARMLAND, at, at);
                    case "grass" -> add(dependencies, GRASS, at, at);
                    case "variety" -> add(dependencies, Interests.CROP, feet, feet);
                    case "bees", "water", "access" -> {
                        int reach = criterion.equals("bees")
                            ? Math.min(16, RoomUses.parameter(use, criterion, "reach", 4)) : 1;
                        BlockPos center = criterion.equals("access") ? feet : at;
                        long mask = criterion.equals("bees") ? BEES : criterion.equals("water") ? WATER : ACCESS;
                        add(dependencies, mask, center.offset(-reach, -1, -reach), center.offset(reach, 2, reach));
                    }
                    case "enclosure" -> {
                        add(dependencies, GEOMETRY | BARRIER, feet.below(), feet.above(2));
                        for (Direction side : Direction.Plane.HORIZONTAL) {
                            BlockPos beside = feet.relative(side);
                            add(dependencies, GEOMETRY | BARRIER, beside.below(), beside.above(2));
                        }
                    }
                    case "light", "safety" -> {
                        add(dependencies, GEOMETRY | Interests.LIGHT_EMITTING,
                            feet.offset(-15, -15, -15), feet.offset(15, 15, 15));
                        if (criterion.equals("light") && use.parameters().containsKey("light.crops_only")) {
                            add(dependencies, Interests.CROP, feet, feet);
                        }
                        if (criterion.equals("safety")) {
                            add(dependencies, Fields.FIELD_INTEREST, feet.offset(-8, -8, -8), feet.offset(8, 8, 8));
                        }
                    }
                    case "shelter" -> add(dependencies, Interests.ANY, feet, feet.atY(level.getMaxBuildHeight() - 1));
                    case "comfort" -> add(dependencies, Fields.FIELD_INTEREST,
                        feet.offset(-8, -8, -8), feet.offset(8, 8, 8));
                    default -> { }
                }
            }
        }
        // A rebuild also invalidates criteria with no block-state dependency (e.g. animals).
        dependencies.computeIfAbsent(0L, ignored -> new HashMap<>());
        BlockWatch.Shape.cells(cells).sections().forEach((section, bits) ->
            dependencies.get(0L).put(section, bits));
        List<BlockWatch.Handle> handles = new ArrayList<>();
        dependencies.forEach((mask, sections) -> handles.add(BlockWatch.watch(level, () -> sections, mask, listener)));
        return handles;
    }

    private static void add(Map<Long, Map<Long, long[]>> dependencies, long interest, BlockPos min, BlockPos max) {
        var sections = dependencies.computeIfAbsent(interest, ignored -> new HashMap<>());
        BlockWatch.Shape.box(BoundingBox.fromCorners(min, max)).sections().forEach((section, bits) -> {
            long[] merged = sections.computeIfAbsent(section, ignored -> new long[64]);
            for (int i = 0; i < merged.length; i++) {
                merged[i] |= bits[i];
            }
        });
    }

    static boolean affectsLight(BlockWatch.Change change) {
        return (Interests.change(change.before(), change.after()) & GEOMETRY) != 0
            || change.before().getLightEmission() != change.after().getLightEmission();
    }

    static long enclosureInterest() {
        return GEOMETRY | BARRIER;
    }

    static final class Survey {
        private final ServerLevel level;
        private final RoomUses.Use use;
        private final Set<BlockPos> cells;
        private final Set<BlockPos> stores;
        private final Set<BlockPos> floor = new HashSet<>();
        private final Set<BlockPos> feet = new HashSet<>();
        private final Map<String, Integer> scores = new LinkedHashMap<>();
        private final Map<String, Score> counters = new LinkedHashMap<>();
        private final Set<String> dirtyCriteria = new LinkedHashSet<>();
        private final Map<String, Set<BlockPos>> dirtySamples = new LinkedHashMap<>();
        private Iterator<BlockPos> remaining;
        private BlockPos anchor;
        private int criterion = -1;
        private Score score;
        private boolean unavailable;
        private Set<BlockPos> enclosureReads = Set.of();

        Set<BlockPos> enclosureReads() {
            return score != null && score.name.equals("enclosure") ? score.enclosureReads : enclosureReads;
        }

        Survey(ServerLevel level, RoomUses.Use use, Set<BlockPos> cells, Set<BlockPos> stores) {
            this.level = level;
            this.use = use;
            this.cells = cells;
            this.stores = stores;
            remaining = cells.iterator();
        }

        // Each step consumes at most one region cell or one criterion probe.
        boolean step() {
            if (criterion == -1) {
                if (remaining.hasNext()) {
                    BlockPos at = remaining.next();
                    if (!level.isLoaded(at)) {
                        unavailable = true;
                        return true;
                    }
                    if (!cells.contains(at.below())) {
                        floor.add(at);
                        if (anchor == null || at.compareTo(anchor) < 0) {
                            anchor = at;
                        }
                        if (!use.region().equals("excavation")) {
                            feet.add(at.above());
                        }
                    }
                    if (use.region().equals("excavation")
                            && level.getBlockState(at).getCollisionShape(level, at).isEmpty()
                            && Footing.holdsAbove(level, at.below())) {
                        feet.add(at);
                    }
                    return false;
                }
                criterion = 0;
            }
            if (criterion == use.criteria().size()) {
                return stepDirty();
            }
            if (score == null) {
                score = new Score(use.criteria().get(criterion));
            }
            if (score.step()) {
                scores.put(score.name, score.result());
                counters.put(score.name, score);
                if (score.name.equals("enclosure")) {
                    enclosureReads = Set.copyOf(score.enclosureReads);
                }
                score = null;
                criterion++;
            }
            return false;
        }

        boolean update(List<BlockWatch.Change> changes) {
            if (unavailable || criterion != use.criteria().size()) {
                return false;
            }
            for (BlockWatch.Change change : changes) {
                if (change.rebuild()) {
                    return false;
                }
                long mask = Interests.change(change.before(), change.after());
                if ((mask & (Interests.SOLID | Interests.PASSABLE)) != 0 && use.region().equals("excavation")) {
                    return false; // the set of walkable feet may have changed
                }
            }
            for (BlockWatch.Change change : changes) {
                var before = change.before();
                var after = change.after();
                long mask = Interests.change(before, after);
                for (Score counter : counters.values()) {
                    counter.update(change);
                    scores.put(counter.name, counter.result());
                }
                if ((mask & (Interests.SOLID | Interests.PASSABLE)) != 0) {
                    dirty("enclosure");
                    resample("light", change.cell(), 15);
                    resample("safety", change.cell(), 15);
                }
                resampleShelter(change.cell());
                if ((mask & BARRIER) != 0) {
                    dirty("enclosure");
                }
                if (before.getLightEmission() != after.getLightEmission()) {
                    resample("light", change.cell(), 15);
                    resample("safety", change.cell(), 15);
                }
                if ((mask & Fields.FIELD_INTEREST) != 0) {
                    resample("comfort", change.cell(), 8);
                    resample("safety", change.cell(), 8);
                }
                if (before.is(Blocks.WATER) || after.is(Blocks.WATER)) {
                    dirty("water");
                }
                if (before.is(Blocks.BEEHIVE) || after.is(Blocks.BEEHIVE)
                        || before.is(Blocks.BEE_NEST) || after.is(Blocks.BEE_NEST)) {
                    dirty("bees");
                }
                if (access(before) != access(after)) {
                    dirty("access");
                }
            }
            return true;
        }

        void recheckLight(Set<BlockPos> changes) {
            for (BlockPos cell : changes) {
                resample("light", cell, 15);
                resample("safety", cell, 15);
                resampleShelter(cell);
            }
        }

        private void resampleShelter(BlockPos changed) {
            if (!counters.containsKey("shelter")) {
                return;
            }
            for (BlockPos cell : feet) {
                if (cell.getX() == changed.getX() && cell.getZ() == changed.getZ()
                        && cell.getY() <= changed.getY()) {
                    dirtySamples.computeIfAbsent("shelter", ignored -> new LinkedHashSet<>()).add(cell);
                }
            }
        }

        private static boolean access(BlockState state) {
            return state.is(BlockTags.RAILS) || state.is(Blocks.LADDER) || state.is(Blocks.SCAFFOLDING);
        }

        private void dirty(String name) {
            if (counters.containsKey(name)) {
                dirtyCriteria.add(name);
            }
        }

        private void resample(String name, BlockPos changed, int radius) {
            if (!counters.containsKey(name)) {
                return;
            }
            Set<BlockPos> pending = dirtySamples.computeIfAbsent(name, ignored -> new LinkedHashSet<>());
            for (BlockPos cell : feet) {
                if (Math.abs(cell.getX() - changed.getX()) <= radius
                        && Math.abs(cell.getY() - changed.getY()) <= radius
                        && Math.abs(cell.getZ() - changed.getZ()) <= radius) {
                    pending.add(cell);
                }
            }
        }

        boolean pending() {
            return score != null || !dirtyCriteria.isEmpty() || !dirtySamples.isEmpty();
        }

        private boolean stepDirty() {
            if (score == null && !dirtyCriteria.isEmpty()) {
                String next = dirtyCriteria.iterator().next();
                dirtyCriteria.remove(next);
                score = new Score(next);
            }
            if (score != null) {
                if (score.step()) {
                    scores.put(score.name, score.result());
                    counters.put(score.name, score);
                    if (score.name.equals("enclosure")) {
                        enclosureReads = Set.copyOf(score.enclosureReads);
                    }
                    score = null;
                }
                return false;
            }
            if (!dirtySamples.isEmpty()) {
                var next = dirtySamples.entrySet().iterator().next();
                if (next.getValue().isEmpty()) {
                    dirtySamples.remove(next.getKey());
                } else {
                    var at = next.getValue().iterator().next();
                    next.getValue().remove(at);
                    Score counter = counters.get(next.getKey());
                    counter.resample(at, level.getBlockState(at));
                    scores.put(counter.name, counter.result());
                }
                return false;
            }
            return true;
        }

        HousingRooms.Cached result() {
            if (unavailable || anchor == null) {
                return null;
            }
            // In the order the space's data lists its criteria, so every card of a kind reads alike.
            Map<String, Integer> ordered = new LinkedHashMap<>();
            for (String criterion : use.criteria()) {
                Integer score = scores.get(criterion);
                if (score != null) {
                    ordered.put(criterion, score);
                }
            }
            var grade = HousingRooms.Grade.ofTier(HousingRooms.grade(ordered.values(), true, false));
            var name = Component.translatable("folkways.housing.use." + use.id().getPath());
            var room = new HousingRooms.Room(grade, floor.size(), 0, 0, true, true, false, "complete",
                0, 0, 0, null, name, advice(ordered));
            return new HousingRooms.Cached(room, anchor, Set.of(),
                Collections.unmodifiableSet(feet.isEmpty() ? floor : feet), Set.of(), Set.of(),
                Vec3.atCenterOf(anchor), level.getGameTime(), Set.copyOf(use.serves()), null,
                use.id().getPath(), Collections.unmodifiableMap(ordered), use.region(), cells);
        }

        /**
         * What would raise the space most, as a room's card suggests it: the weakest criterion, the first listed among
         * equals, what it would score after the step and the grade that would bring.
         */
        static Component advice(Map<String, Integer> scores) {
            String weakest = null;
            for (var entry : scores.entrySet()) {
                if (entry.getValue() < 4 && (weakest == null || entry.getValue() < scores.get(weakest))) {
                    weakest = entry.getKey();
                }
            }
            if (weakest == null) {
                return Component.translatable("folkways.room.advice.complete");
            }
            // A criterion that is met or not jumps straight to full marks.
            int next = switch (weakest) {
                case "bees", "water", "access", "enclosure" -> 4;
                default -> scores.get(weakest) + 1;
            };
            Map<String, Integer> raised = new LinkedHashMap<>(scores);
            raised.put(weakest, next);
            return Component.translatable("folkways.room.advice", Component.translatable("folkways.room.advice." + weakest),
                Component.translatable("folkways.room.card." + weakest), next,
                HousingRooms.Grade.ofTier(HousingRooms.grade(raised.values(), true, false)).title());
        }

        private final class Score {
            private final String name;
            private final Iterator<BlockPos> positions;
            private final Map<BlockPos, Double> sampled = new LinkedHashMap<>();
            private final Map<Block, Integer> crops = new LinkedHashMap<>();
            private final Set<Animal> animals = new HashSet<>();
            private final Set<BlockPos> enclosureReads = new HashSet<>();
            private Iterator<BlockPos> probes = Collections.emptyIterator();
            private BlockPos at;
            private int count;
            private double sum;
            private double distance = Double.MAX_VALUE;
            private boolean found;
            private boolean escaped;

            Score(String name) {
                this.name = name;
                positions = switch (name) {
                    case "hydration", "farmland", "bees", "water", "grass" -> floor.iterator();
                    default -> feet.iterator();
                };
            }

            boolean step() {
                if (escaped || found && (name.equals("bees") || name.equals("water") || name.equals("access"))
                        || name.equals("storage") && distance <= 64) {
                    return true;
                }
                if (probes.hasNext()) {
                    BlockPos near = probes.next();
                    if (name.equals("storage")) {
                        distance = Math.min(distance, at.distSqr(near));
                    } else if (level.isLoaded(near)) {
                        var state = level.getBlockState(near);
                        found |= switch (name) {
                            case "bees" -> state.is(Blocks.BEE_NEST) || state.is(Blocks.BEEHIVE);
                            case "water" -> state.is(Blocks.WATER) && level.getFluidState(near).isSource();
                            case "access" -> state.is(BlockTags.RAILS) || state.is(Blocks.LADDER)
                                || state.is(Blocks.SCAFFOLDING);
                            default -> false;
                        };
                    }
                    return false;
                }
                if (!positions.hasNext()) {
                    return true;
                }
                at = positions.next();
                var state = level.getBlockState(at);
                count++;
                switch (name) {
                    case "hydration" -> sum += state.getBlock() instanceof FarmBlock
                        && state.getValue(FarmBlock.MOISTURE) > 0 ? 1 : 0;
                    case "farmland" -> sum += state.getBlock() instanceof FarmBlock ? 1 : 0;
                    case "light", "comfort", "safety", "shelter" -> {
                        count--; // resample owns both the count and the sum for these criteria
                        resample(at, state);
                    }
                    case "variety" -> {
                        if (state.getBlock() instanceof CropBlock) {
                            crops.merge(state.getBlock(), 1, Integer::sum);
                        }
                    }
                    case "bees", "water", "access" -> {
                        int reach = name.equals("bees") ? Math.min(16, RoomUses.parameter(use, name, "reach", 4)) : 1;
                        probes = BlockPos.betweenClosed(at.offset(-reach, -1, -reach),
                            at.offset(reach, 2, reach)).iterator();
                    }
                    case "enclosure" -> {
                        if (standable(level, at)) {
                            found = true;
                            escaped = escapes(level, feet, at, enclosureReads);
                        }
                    }
                    case "crowding" -> animals.addAll(level.getEntitiesOfClass(Animal.class, new AABB(at).inflate(0, 1, 0)));
                    case "grass" -> sum += state.is(Blocks.GRASS_BLOCK) ? 1 : 0;
                    case "storage" -> probes = stores.iterator();
                    default -> { }
                }
                return false;
            }

            void update(BlockWatch.Change change) {
                var before = change.before();
                var after = change.after();
                if (floor.contains(change.cell())) {
                    switch (name) {
                        case "hydration" -> sum += hydrated(after) - hydrated(before);
                        case "farmland" -> sum += farmland(after) - farmland(before);
                        case "grass" -> sum += (after.is(Blocks.GRASS_BLOCK) ? 1 : 0)
                            - (before.is(Blocks.GRASS_BLOCK) ? 1 : 0);
                        default -> { }
                    }
                }
                if (feet.contains(change.cell()) && name.equals("light")
                        && use.parameters().containsKey("light.crops_only")
                        && (before.getBlock() instanceof CropBlock) != (after.getBlock() instanceof CropBlock)) {
                    resample(change.cell(), level.getBlockState(change.cell()));
                }
                if (feet.contains(change.cell()) && name.equals("variety")) {
                    if (before.getBlock() instanceof CropBlock) {
                        crops.merge(before.getBlock(), -1, SpaceCriteria::tally);
                    }
                    if (after.getBlock() instanceof CropBlock) {
                        crops.merge(after.getBlock(), 1, SpaceCriteria::tally);
                    }
                }
            }

            private void resample(BlockPos cell, BlockState state) {
                Double previous = sampled.remove(cell);
                if (previous != null) {
                    sum -= previous;
                    count--;
                }
                if (name.equals("light") && use.parameters().containsKey("light.crops_only")
                        && !(state.getBlock() instanceof CropBlock)) {
                    return;
                }
                double value = switch (name) {
                    case "light" -> level.getMaxLocalRawBrightness(cell) >= RoomUses.parameter(use, name, "minimum", 8)
                        ? 1 : 0;
                    case "comfort" -> Fields.value(level, Fields.COMFORT, cell);
                    case "safety" -> Fields.value(level, Fields.SAFETY, cell);
                    case "shelter" -> level.canSeeSky(cell) ? 0 : 1;
                    default -> 0;
                };
                sampled.put(cell, value);
                sum += value;
                count++;
            }

            private int hydrated(net.minecraft.world.level.block.state.BlockState state) {
                return state.getBlock() instanceof FarmBlock && state.getValue(FarmBlock.MOISTURE) > 0 ? 1 : 0;
            }

            private int farmland(net.minecraft.world.level.block.state.BlockState state) {
                return state.getBlock() instanceof FarmBlock ? 1 : 0;
            }

            int result() {
                return switch (name) {
                    case "hydration", "farmland", "light", "shelter", "grass" ->
                        (int) Math.round(4 * sum / Math.max(1, count));
                    case "comfort", "safety" -> net.minecraft.util.Mth.clamp((int) Math.round(sum / Math.max(1, count)), 0, 4);
                    case "variety" -> Math.min(4, crops.size());
                    case "bees", "water", "access", "enclosure" -> found && !escaped ? 4 : 0;
                    case "crowding" -> Math.min(4, feet.size() / Math.max(1, animals.size())
                        / RoomUses.parameter(use, name, "cells_per_point", 2));
                    case "storage" -> distance <= 64 ? 4 : distance <= 256 ? 3 : distance <= 1024 ? 2
                        : distance <= 4096 ? 1 : 0;
                    default -> 0;
                };
            }
        }
    }

    // The original flood visited every standable seed, even disconnected ones. Checking every seed's
    // outgoing edges is equivalent: an edge leaving the marked cells is an escape.
    private static boolean escapes(ServerLevel level, Set<BlockPos> cells, BlockPos at,
            Set<BlockPos> read) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = at.relative(side);
            if (!level.isLoaded(beside)) {
                return true;
            }
            if (barrier(level, beside) || barrier(level, beside.below())) {
                continue;
            }
            BlockPos next = null;
            if (standable(level, beside.above()) && Footing.isPassable(level, at.above(2))) {
                next = beside.above();
            } else if (standable(level, beside)) {
                next = beside;
            } else if (Footing.isPassable(level, beside) && Footing.isPassable(level, beside.above())) {
                if (!cells.contains(beside)) {
                    return true;
                }
                for (BlockPos lower = beside.below(); lower.getY() >= level.getMinBuildHeight(); lower = lower.below()) {
                    read.add(lower);
                    read.add(lower.below());
                    read.add(lower.above());
                    if (standable(level, lower)) {
                        next = lower;
                        break;
                    }
                    if (!Footing.isPassable(level, lower)) {
                        break;
                    }
                }
            }
            if (next != null && !cells.contains(next)) {
                return true;
            }
        }
        return false;
    }

    private static boolean barrier(ServerLevel level, BlockPos at) {
        var state = level.getBlockState(at);
        return state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS)
            || state.getBlock() instanceof FenceGateBlock && !state.getValue(FenceGateBlock.OPEN);
    }

    private static boolean standable(ServerLevel level, BlockPos at) {
        return !barrier(level, at) && !barrier(level, at.below()) && Footing.withFeetAt(level, at);
    }

    /** A crop count moved by a change, dropped once it reaches zero. */
    private static Integer tally(Integer count, Integer by) {
        int sum = count + by;
        return sum == 0 ? null : sum;
    }
}

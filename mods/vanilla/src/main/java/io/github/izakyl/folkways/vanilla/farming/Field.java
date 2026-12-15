package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.Loaded;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.front.api.PastDay;
import io.github.izakyl.folkways.core.front.api.ZoneView;
import io.github.izakyl.folkways.vanilla.world.GeometryCache;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import java.util.UUID;

final class Field {

    // How far a body stands from the cell it works: as far as its hands reach, a level up or down.
    private static final int REACH = (int) Math.floor(Reach.PLAYER_BLOCK_REACH);

    static final Comparator<BlockPos> SCAN_ORDER =
        Comparator.comparingInt((BlockPos cell) -> cell.getY())
            .thenComparingInt(BlockPos::getX)
            .thenComparingInt(BlockPos::getZ);

    private final Realm realm;
    private final FieldChores harvesting;
    private final FieldChores tilling;
    private final FieldChores sowing;
    private final FieldChores framing;
    private final List<FieldChores> fertilizing = new ArrayList<>();

    private final Tillage.Clearing clearing;

    private Crop crop;

    private final Set<BlockPos> allowed = new LinkedHashSet<>();
    private final List<Job> harvest = new ArrayList<>();
    private final List<Job> till = new ArrayList<>();
    private final List<Job> plant = new ArrayList<>();
    private final List<Job> frame = new ArrayList<>();
    private record Cut(List<BlockPos> roots, List<BlockPos> canopy) { }
    private static final long TREE = Interests.register("field_tree", state ->
        state.is(net.minecraft.tags.BlockTags.LOGS) || state.is(net.minecraft.tags.BlockTags.LEAVES)
            || Felling.attachment(state));
    private record PlantInput(BlockState ground, BlockState standing) { }
    private record Light(int brightness, boolean sky) { }
    private static final long CANE = Interests.register("field_cane", state ->
        state.is(net.minecraft.world.level.block.Blocks.SUGAR_CANE) || state.is(net.minecraft.world.level.block.Blocks.BAMBOO));
    private final GeometryCache<BlockPos, PlantInput> planting = new GeometryCache<>();
    private final GeometryCache<BlockPos, Boolean> tillable = new GeometryCache<>();
    private final GeometryCache<BlockPos, Boolean> emptyPlant = new GeometryCache<>();
    private final GeometryCache<BlockPos, Boolean> room = new GeometryCache<>();
    private final GeometryCache<UUID, List<BlockPos>> frames = new GeometryCache<>();
    private final GeometryCache<BlockPos, Cut> cuts = new GeometryCache<>();
    private final GeometryCache<BlockPos, Boolean> standing = new GeometryCache<>();
    private final Set<BlockPos> inspected = new LinkedHashSet<>();
    private final Set<BlockPos> inspectedFeet = new LinkedHashSet<>();
    private final Set<BlockPos> inspectedPlants = new LinkedHashSet<>();
    private final Set<BlockPos> inspectedTill = new LinkedHashSet<>();
    private final Set<BlockPos> inspectedEmpty = new LinkedHashSet<>();
    private final Set<BlockPos> inspectedRoom = new LinkedHashSet<>();
    private final Set<UUID> inspectedFrames = new LinkedHashSet<>();
    private long sweep = Long.MIN_VALUE;

    Field(Crop crop, Tillage.Clearing clearing, WorldPos anchor, Runnable changed, PastDay made) {
        this.crop = crop;
        this.clearing = clearing;
        this.realm = anchor.realm();
        this.harvesting = new FieldChores("harvest", Field::cutOrFell, changed, made);
        this.tilling = new FieldChores("till", chore -> new TillNode(chore, clearing), changed, made);
        this.sowing = new FieldChores("sow", PlantNode::new, changed, made);
        this.framing = new FieldChores("frame", FrameNode::new, changed, made);
    }

    // What one zone's scan found wanting: stands ripe to cut, ground to till, and stands to sow or frame to lay first.
    record Tally(int ripe, int till, int sow, int protectedCells) {
    }

    List<FieldChores> chores() {
        List<FieldChores> all = new ArrayList<>(List.of(harvesting, tilling, sowing, framing));
        all.addAll(fertilizing);
        return all;
    }

    Tally scan(ServerLevel level, ZoneView zone, Crop parsed, long stamp) {
        return scan(level, zone, parsed, stamp, null);
    }

    Tally scan(ServerLevel level, ZoneView zone, Crop parsed, long stamp, BonemealBudget budget) {
        begin(stamp);
        crop = parsed;
        int ripeBefore = harvest.size();
        int tillBefore = till.size();
        int sowBefore = plant.size() + frame.size();
        Set<BlockPos> sown = new LinkedHashSet<>();
        Set<BlockPos> claimed = new LinkedHashSet<>();
        List<BlockPos> ground = new ArrayList<>(zone.cells());
        ground.sort(SCAN_ORDER);
        allowed.addAll(ground);
        Map<BlockPos, Boolean> footed = new HashMap<>();
        Plot plot = Plot.of(zone.cells());
        int protectedCells = 0;
        List<Job> feeding = new ArrayList<>();
        Set<BlockPos> feedable = new LinkedHashSet<>();
        List<FieldChores> otherChores = List.of(harvesting, tilling, sowing, framing);
        for (BlockPos cell : ground) {
            if (!Loaded.around(level, cell, crop.reach())) {
                continue;
            }
            if (Facilities.protectedAt(level, cell) || Facilities.protectedAt(level, cell.above())) {
                protectedCells++;
                allowed.remove(cell);
                continue;
            }
            PlantInput input = input(level, cell);
            BlockState state = input.ground();
            // Fruit picked where it hangs is read afresh: the tree's own survey would fell it.
            Cut cut = crop.picksInPlace() ? directCut(level, cell) : cut(level, cell);
            List<BlockPos> ripe = crop.picksInPlace()
                ? unclaimedOnly(cut.roots(), claimed)
                : unclaimed(cut.roots(), claimed);
            boolean hoe = tillable(level, cell, state);
            stake(level, plot, cell, sown, footed).ifPresent(plant::add);
            WorldPos at = WorldPos.of(level, cell);
            if (budget != null && budget.enabled() && cut.roots().isEmpty() && !hoe
                    && BonemealNode.valid(level, crop, cell)
                    && otherChores.stream().noneMatch(chore -> chore.busyAt(cell))) {
                feedable.add(cell);
                if (budget.canFeed(level, cell) && !budget.chores().busyAt(cell)) {
                    Stances.of(level, footings(level, cell.above(), footed)).ifPresent(from ->
                        feeding.add(new Job(at, List.of(cell.above()), from, cell)));
                }
            }
            if (ripe.isEmpty() && !hoe) {
                continue;
            }
            Set<BlockPos> feet = footings(level, cell.above(), footed);
            if (!ripe.isEmpty()) {
                // A berry bush does not collide with a body, but standing inside its thorns is not a picking stance.
                Set<BlockPos> harvestFeet = feet;
                if (crop.picksByHand()) {
                    harvestFeet = new LinkedHashSet<>(feet);
                    harvestFeet.removeIf(foot -> crop.grows(level.getBlockState(foot)));
                }
                Optional<Stances> harvestStances = Stances.of(level, harvestFeet);
                if (harvestStances.isPresent() && crop.picksInPlace()) {
                    // A tree is picked fruit by fruit, each its own picking, all from the tree's own stances by
                    // its trunk: the picker stays under the crown while the fruit comes away one at a time.
                    for (BlockPos leaf : ripe) {
                        claimed.add(leaf);
                        harvest.add(new Job(at, List.of(leaf), List.of(), harvestStances.get(), cell, leaf));
                    }
                } else if (harvestStances.isPresent()) {
                    claimed.addAll(ripe);
                    List<BlockPos> canopy = new ArrayList<>(cut.canopy());
                    canopy.removeIf(leaf -> !claimed.add(leaf));
                    harvest.add(new Job(at, ripe, canopy, harvestStances.get(), cell));
                }
            }
            if (hoe) {
                Stances.of(level, feet).ifPresent(footings -> till.add(new Job(at, List.of(cell), footings, cell)));
            }
        }
        stakeFrame(level, plot, zone.id());
        if (budget != null) {
            // A partly sown stand or a frame that is about to change takes precedence over fertilizing.
            feedable.removeAll(sown.stream().map(BlockPos::below).toList());
            frame.forEach(job -> feedable.remove(job.cell()));
            feeding.removeIf(job -> !feedable.contains(job.cell()));
            budget.plan(level, crop, feeding, feedable);
            fertilizing.add(budget.chores());
        }
        return new Tally(harvest.size() - ripeBefore, till.size() - tillBefore, plant.size() + frame.size() - sowBefore,
            protectedCells);
    }

    void settle(long stamp) {
        begin(stamp);
        cuts.retain(inspected::contains);
        standing.retain(inspectedFeet::contains);
        planting.retain(inspectedPlants::contains);
        tillable.retain(inspectedTill::contains);
        emptyPlant.retain(inspectedEmpty::contains);
        room.retain(inspectedRoom::contains);
        frames.retain(inspectedFrames::contains);
        harvesting.settle(crop, harvest, allowed);
        tilling.settle(crop, till, allowed);
        sowing.settle(crop, plant, allowed);
        framing.settle(crop, frame, allowed);
    }

    List<CropSeeds.Sowing> sowingPlans(ServerLevel level) {
        List<io.github.izakyl.folkways.core.plan.api.Grown> goals = new ArrayList<>();
        sowing.goals(level, goals);
        return goals.stream().flatMap(goal -> goal.nodes().stream()).flatMap(node -> node.spec().needs().stream()
            .filter(need -> need.count() > 0).map(need -> new CropSeeds.Sowing(node.id(), need.spec(), need.count()))).toList();
    }

    void close() {
        cuts.close();
        standing.close();
        planting.close();
        tillable.close();
        emptyPlant.close();
        room.close();
        frames.close();
        List.of(harvesting, tilling, sowing, framing).forEach(FieldChores::close);
    }

    private void begin(long stamp) {
        if (sweep == stamp) {
            return;
        }
        sweep = stamp;
        inspected.clear();
        inspectedFeet.clear();
        inspectedPlants.clear();
        inspectedTill.clear();
        inspectedEmpty.clear();
        inspectedRoom.clear();
        inspectedFrames.clear();
        allowed.clear();
        harvest.clear();
        till.clear();
        plant.clear();
        frame.clear();
        fertilizing.clear();
    }

    // Every footing in reach of the cell, so the work can be done from wherever the way there is easiest. Whether a
    // body stands somewhere is looked at once a sweep, for all the cells around it.
    private Set<BlockPos> footings(ServerLevel level, BlockPos target, Map<BlockPos, Boolean> footed) {
        Set<BlockPos> cells = new LinkedHashSet<>();
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -REACH; dz <= REACH; dz++) {
                    BlockPos feet = target.offset(dx, dy, dz);
                    if (Reach.withinReach(feet, target) && footed.computeIfAbsent(feet,
                            at -> footing(level, at))) {
                        cells.add(feet);
                    }
                }
            }
        }
        return cells;
    }

    private boolean footing(ServerLevel level, BlockPos at) {
        inspectedFeet.add(at);
        return standing.get(at, level, at, () -> BlockWatch.Shape.cells(List.of(at.below(), at, at.above())),
            GeometryCache.FOOTING, () -> level.isLoaded(at) && Footing.withFeetAt(level, at));
    }

    private Cut directCut(ServerLevel level, BlockPos ground) {
        List<BlockPos> roots = crop.harvestFrom(level, ground);
        return new Cut(roots, roots.isEmpty() ? List.of() : crop.canopyOf(level, roots));
    }

    private PlantInput input(ServerLevel level, BlockPos ground) {
        inspectedPlants.add(ground);
        return planting.get(ground, level, ground,
            () -> BlockWatch.Shape.cells(List.of(ground, ground.above())), Interests.ANY,
            () -> new PlantInput(level.getBlockState(ground), level.getBlockState(ground.above())));
    }

    private boolean tillable(ServerLevel level, BlockPos ground, BlockState state) {
        if (crop.behavior().isPresent() || !net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getKey(state.getBlock()).getNamespace().equals("minecraft")) {
            return crop.canTill(level, ground, state, Tillage.PLAIN_HOE, clearing);
        }
        inspectedTill.add(ground);
        return tillable.get(ground, level, crop.id(),
            () -> BlockWatch.Shape.cells(List.of(ground, ground.above())), Interests.ANY,
            () -> crop.canTill(level, ground, state, Tillage.PLAIN_HOE, clearing));
    }

    private boolean bare(ServerLevel level, BlockPos base) {
        if (crop.behavior().isPresent() || !crop.id().getNamespace().equals("minecraft")) {
            return crop.bare(level, base);
        }
        inspectedEmpty.add(base);
        // Survival can depend on daylight or block light without any write in this plot.
        Light light = new Light(level.getRawBrightness(base, 0), level.canSeeSky(base));
        return emptyPlant.get(base, level, List.of(crop.id(), light),
            () -> BlockWatch.Shape.around(List.of(base), 1), Interests.ANY, () -> crop.bare(level, base));
    }

    private boolean sowable(ServerLevel level, List<BlockPos> stand, Set<BlockPos> sown) {
        boolean bare = false;
        List<BlockPos> bases = stand.stream().map(BlockPos::above).toList();
        for (BlockPos ground : stand) {
            if (crop.grows(input(level, ground).standing())) {
                continue;
            }
            if (!bare(level, ground.above())) {
                return false;
            }
            bare = true;
        }
        if (!bare) {
            return false;
        }
        if (!(crop.habit() instanceof Habit.Tree tree)) {
            return true;
        }
        for (BlockPos base : bases) {
            for (BlockPos taken : sown) {
                if (tree.claims(base, taken)) {
                    return false;
                }
            }
        }
        BlockPos first = bases.getFirst();
        inspectedRoom.add(first);
        return room.get(first, level, List.of(tree, bases), () -> {
            Set<BlockPos> dependencies = new LinkedHashSet<>();
            for (BlockPos base : bases) {
                for (int up = 1; up < tree.height(); up++) {
                    dependencies.add(base.above(up));
                }
                BlockPos.betweenClosed(base.offset(-tree.radius(), 0, -tree.radius()),
                    base.offset(tree.radius(), 0, tree.radius())).forEach(at -> dependencies.add(at.immutable()));
            }
            return BlockWatch.Shape.cells(dependencies);
        }, Interests.ANY, () -> tree.hasRoom(level, bases, Set.of()));
    }

    private Cut cut(ServerLevel level, BlockPos ground) {
        inspected.add(ground);
        BlockPos base = ground.above();
        if (crop.behavior().isPresent()) {
            if (!crop.behavior().get().blockSurvey()) {
                return directCut(level, ground);
            }
            return cuts.get(ground, level, crop.id(),
                () -> BlockWatch.Shape.around(List.of(base), crop.reach()), Interests.ANY,
                () -> directCut(level, ground));
        }
        if (crop.habit() instanceof Habit.Tree tree) {
            return cuts.tracked(ground, level, crop.habit(), TREE, reads -> {
                List<BlockPos> roots = tree.harvest(level, base, reads);
                return new Cut(roots, roots.isEmpty() ? List.of() : tree.canopy(level, roots, reads));
            });
        }
        if (crop.habit() instanceof Habit.Herb && crop.block() instanceof net.minecraft.world.level.block.CropBlock) {
            return cuts.get(ground, level, crop.id(), () -> BlockWatch.Shape.cells(List.of(base)), Interests.CROP,
                () -> directCut(level, ground));
        }
        if (crop.habit() instanceof Habit.Stem) {
            return cuts.get(ground, level, crop.id(), () -> BlockWatch.Shape.around(List.of(base), 1),
                Interests.ANY, () -> directCut(level, ground));
        }
        if (crop.habit() instanceof Habit.Cane cane) {
            return cuts.tracked(ground, level, crop.id(), CANE, reads ->
                new Cut(cane.harvest(crop, level, base, reads), List.of()));
        }
        return directCut(level, ground);
    }

    private static List<BlockPos> unclaimed(List<BlockPos> cells, Set<BlockPos> claimed) {
        for (BlockPos cell : cells) {
            if (claimed.contains(cell)) {
                return List.of();
            }
        }
        return cells;
    }

    // Fruit picked where it hangs is taken a cell at a time: what one tree's picking already holds, another leaves.
    private static List<BlockPos> unclaimedOnly(List<BlockPos> cells, Set<BlockPos> claimed) {
        return cells.stream().filter(cell -> !claimed.contains(cell)).toList();
    }

    // A stand is sown from its first cell, whole or not at all and as one piece of work: every cell of it in the
    // plot, room for all of it, and somewhere to stand in reach of each cell still bare. A crop sown a cell at a time
    // is a stand of one.
    private Optional<Job> stake(ServerLevel level, Plot plot, BlockPos cell, Set<BlockPos> sown,
            Map<BlockPos, Boolean> footed) {
        List<BlockPos> stand = plot.standAt(level, crop, cell);
        if (stand.isEmpty()) {
            return Optional.empty();
        }
        for (BlockPos ground : stand) {
            if (!level.isLoaded(ground)
                || crop.needsFarmland() && !(input(level, ground).ground().getBlock() instanceof FarmBlock)) {
                return Optional.empty();
            }
        }
        if (!sowable(level, stand, sown)) {
            return Optional.empty();
        }
        List<BlockPos> bare = new ArrayList<>(stand.size());
        Set<BlockPos> reached = null;
        for (BlockPos ground : stand) {
            if (!bare(level, ground.above())) {
                continue;
            }
            bare.add(ground);
            Set<BlockPos> from = footings(level, ground.above(), footed);
            if (reached == null) {
                reached = from;
            } else {
                reached.retainAll(from);
            }
        }
        // Nobody sows a stalk in the way into the cell they stand in.
        if (reached != null) {
            for (BlockPos ground : bare) {
                if (crop.inTheWay(level, ground.above())) {
                    reached.remove(ground.above());
                }
            }
        }
        Optional<Stances> footings = Stances.of(level, reached);
        if (footings.isEmpty()) {
            return Optional.empty();
        }
        for (BlockPos ground : stand) {
            sown.add(ground.above());
        }
        return Optional.of(new Job(WorldPos.of(level, cell), bare, footings.get(), cell));
    }

    // Each frame cell ready to lay is its own work, kept under the plot cell it stands over, and done from wherever in
    // reach of it a body can see it.
    private void stakeFrame(ServerLevel level, Plot plot, UUID zone) {
        if (crop.behavior().isEmpty()) {
            return;
        }
        Map<Long, BlockPos> columns = new HashMap<>();
        for (BlockPos ground : plot.cells()) {
            columns.put(BlockPos.asLong(ground.getX(), 0, ground.getZ()), ground);
        }
        CropBehavior adapted = crop.behavior().get();
        List<BlockPos> ready;
        if (adapted.blockSurvey()) {
            inspectedFrames.add(zone);
            int low = plot.cells().stream().mapToInt(BlockPos::getY).min().orElse(0);
            int high = plot.cells().stream().mapToInt(BlockPos::getY).max().orElse(0);
            ready = frames.get(zone, level, List.of(crop.id(), plot.cells()), () ->
                BlockWatch.Shape.columns(plot.cells(), adapted.frameReach(), new BoundingBox(
                    Integer.MIN_VALUE, low, Integer.MIN_VALUE, Integer.MAX_VALUE, high + crop.reach(), Integer.MAX_VALUE)),
                Interests.ANY, () -> adapted.frameCells(level, plot.cells()));
        } else {
            ready = adapted.frameCells(level, plot.cells());
        }
        for (BlockPos at : ready) {
            BlockPos ground = columns.get(BlockPos.asLong(at.getX(), 0, at.getZ()));
            if (ground == null || !level.isLoaded(at)) {
                continue;
            }
            Stances.of(level, overhead(level, at))
                .ifPresent(footings -> frame.add(new Job(WorldPos.of(level, at), List.of(at), footings, ground)));
        }
    }

    // A frame goes up over the heads of those laying it, so it is reached from the eyes, as a hand reaches.
    private static Set<BlockPos> overhead(ServerLevel level, BlockPos target) {
        Set<BlockPos> cells = new LinkedHashSet<>();
        Vec3 aim = Vec3.atCenterOf(target);
        for (BlockPos feet : Reach.footingsAround(level, target, REACH + 1, REACH + 1)) {
            if (Vec3.atBottomCenterOf(feet).add(0, Reach.EYE_HEIGHT, 0).distanceToSqr(aim)
                    <= Reach.PLAYER_BLOCK_REACH * Reach.PLAYER_BLOCK_REACH && Reach.inSight(level, feet, target)) {
                cells.add(feet);
            }
        }
        return cells;
    }

    private static Node cutOrFell(FarmNode.Chore chore) {
        return chore.crop().habit() instanceof Habit.Tree && !chore.crop().picksInPlace()
            ? new FellNode(chore)
            : new HarvestNode(chore);
    }
}

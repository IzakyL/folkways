package io.github.izakyl.folkways.vanilla.groundwork;

import io.github.izakyl.folkways.vanilla.world.GeometryCache;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.farming.FarmingContent;
import io.github.izakyl.folkways.vanilla.farming.Felling;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Weeds, trees and loose stacks in a zone, read off the world one sweep at a time.
final class Survey {

    // How far a body stands from the cell it works: as far as its hands reach.
    private static final int REACH = (int) Math.floor(Reach.PLAYER_BLOCK_REACH);

    private static final Comparator<BlockPos> UPWARD =
        Comparator.comparingInt((BlockPos cell) -> cell.getY())
            .thenComparingInt(BlockPos::getX)
            .thenComparingInt(BlockPos::getZ);

    private record Tree(List<BlockPos> trunk, List<BlockPos> canopy) { }
    private record Fallen(boolean valid, List<BlockPos> decorations, Set<BlockPos> members) { }
    private record Plant(List<BlockPos> cells, BlockPos root) { }
    private static final long FALLEN = Interests.register("groundwork_fallen", state ->
        FallenLogs.log(state) || FallenLogs.decoration(state) || state.is(BlockTags.LEAVES) || state.isSolid());
    private static final long WEED = Interests.register("groundwork_weed", state -> FarmingContent.weed(state, true, true));
    private static final long FORAGE = Interests.register("groundwork_forage", Foraging::plant);
    private static final long TREE = Interests.register("groundwork_tree", state ->
        state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || Felling.attachment(state));
    static final class Geometry {
        final GeometryCache<BlockPos, Tree> trees = new GeometryCache<>();
        final GeometryCache<BlockPos, Fallen> fallen = new GeometryCache<>();
        final GeometryCache<BlockPos, Plant> forage = new GeometryCache<>();
        final GeometryCache<BlockPos, BlockState> weeds = new GeometryCache<>();
        final GeometryCache<BlockPos, Boolean> footing = new GeometryCache<>();

        void close() {
            trees.close();
            fallen.close();
            forage.close();
            weeds.close();
            footing.close();
        }
    }

    static final class Drops {
        final GeometryCache<UUID, Optional<Stances>> geometry = new GeometryCache<>();
        final Set<UUID> order = new TreeSet<>();
    }

    private boolean discovering;

    Survey discovering() {
        discovering = true;
        return this;
    }

    private final ServerLevel level;
    private final Set<BlockPos> cells;
    private final Geometry geometry;
    private final Map<BlockPos, Boolean> footed = new HashMap<>();

    Survey(ServerLevel level, Set<BlockPos> cells) {
        this(level, cells, null);
    }

    Survey(ServerLevel level, Set<BlockPos> cells, Geometry geometry) {
        this.geometry = geometry;
        this.level = level;
        this.cells = cells;
    }

    // Fallen wood needs no canopy. Only its marked logs go; their small decorations come away first.
    List<Job> fallen(Predicate<BlockPos> member, Predicate<BlockState> kept, Set<BlockPos> claimed) {
        Predicate<BlockPos> spared = cell -> member.test(cell) || kept.test(level.getBlockState(cell));
        List<Job> jobs = new ArrayList<>();
        for (BlockPos cell : sorted(UPWARD)) {
            if (claimed.contains(cell) || member.test(cell)) {
                continue;
            }
            Fallen fallen = geometry == null ? fallen(cell, ignored -> { })
                : geometry.fallen.tracked(cell, level, cell, FALLEN, reads -> fallen(cell, reads));
            if (!fallen.valid() || kept.test(level.getBlockState(cell)) || fallen.members().stream().anyMatch(member)) {
                continue;
            }
            List<BlockPos> decorations = fallen.decorations();
            if (decorations.stream().anyMatch(spared)) {
                continue;
            }
            stances(cell).ifPresent(where -> jobs.add(new Job("fallen:" + Job.keyOf(cell), site(cell),
                cell, List.of(cell), decorations, where)));
        }
        return jobs;
    }

    private Fallen fallen(BlockPos cell, java.util.function.Consumer<BlockPos> reads) {
        reads.accept(cell);
        if (!level.isLoaded(cell) || !FallenLogs.horizontal(level.getBlockState(cell))) {
            return new Fallen(false, List.of(), Set.of());
        }
        Set<BlockPos> members = new HashSet<>();
        FallenLogs fallen = new FallenLogs(level, at -> {
            members.add(at.immutable());
            return false;
        }, reads);
        boolean valid = fallen.at(cell);
        return new Fallen(valid, valid ? fallen.decorations(cell) : List.of(), Set.copyOf(members));
    }

    List<Job> weed(Predicate<BlockState> pulled) {
        List<Job> jobs = new ArrayList<>();
        for (BlockPos cell : sorted(UPWARD)) {
            BlockState weed = geometry == null ? (level.isLoaded(cell) ? level.getBlockState(cell) : null)
                : geometry.weeds.get(cell, level, cell, () -> BlockWatch.Shape.cells(List.of(cell)), WEED,
                    () -> level.isLoaded(cell) ? level.getBlockState(cell) : null);
            if (weed != null && weedAt(weed, pulled)) {
                stances(cell).ifPresent(where -> jobs.add(Job.at(cell, site(cell), where)));
            }
        }
        return jobs;
    }

    List<Job> forage(Predicate<BlockPos> spared, Set<BlockPos> claimed) {
        List<Job> jobs = new ArrayList<>();
        Set<BlockPos> found = new HashSet<>();
        for (BlockPos cell : sorted(UPWARD)) {
            if (found.contains(cell)) {
                continue;
            }
            Plant structure = geometry == null ? plant(cell, ignored -> { })
                : geometry.forage.tracked(cell, level, cells, FORAGE, reads -> plant(cell, reads));
            List<BlockPos> plant = structure.cells();
            if (plant.isEmpty() || plant.stream().anyMatch(at -> claimed.contains(at) || spared.test(at)
                    || level.getBlockState(at).getDestroySpeed(level, at) < 0.0F)) {
                continue;
            }
            BlockPos root = structure.root();
            stances(root).ifPresent(where -> {
                found.addAll(plant);
                jobs.add(new Job(Job.keyOf(root), site(root), root, plant, List.of(), where));
            });
        }
        return jobs;
    }

    private Plant plant(BlockPos cell, java.util.function.Consumer<BlockPos> reads) {
        reads.accept(cell);
        if (!level.isLoaded(cell) || !Foraging.root(level.getBlockState(cell))) {
            return new Plant(List.of(), cell);
        }
        List<BlockPos> plant = Foraging.cells(level, cell, cells, reads);
        return new Plant(plant, !plant.isEmpty() && Foraging.vine(level.getBlockState(cell)) ? plant.get(plant.size() - 1) : cell);
    }

    // A tree is felled from the foot of its trunk in the box, whole, the way a wood lot fells one. A log with no
    // leaves of its own is no tree, but a beam or a wall, and stays.
    List<Job> fell() {
        List<Job> jobs = new ArrayList<>();
        Set<BlockPos> claimed = new LinkedHashSet<>();
        for (BlockPos cell : sorted(UPWARD)) {
            if (claimed.contains(cell) || !level.isLoaded(cell) || !level.getBlockState(cell).is(BlockTags.LOGS)
                || level.getBlockState(cell.below()).is(BlockTags.LOGS)) {
                continue;
            }
            Tree structure = geometry == null ? tree(cell, ignored -> { })
                : geometry.trees.tracked(cell, level, cell, TREE, reads -> tree(cell, reads));
            List<BlockPos> tree = structure.trunk();
            if (tree.isEmpty() || tree.stream().anyMatch(claimed::contains)) {
                continue;
            }
            List<BlockPos> canopy = structure.canopy();
            if (canopy.stream().noneMatch(leaf -> Felling.leaf(level.getBlockState(leaf)))) {
                continue;
            }
            Optional<Stances> where = stances(cell);
            if (where.isEmpty()) {
                continue;
            }
            claimed.addAll(tree);
            jobs.add(new Job(Job.keyOf(cell), site(cell), cell, tree, canopy, where.get()));
        }
        return jobs;
    }

    private Tree tree(BlockPos cell, java.util.function.Consumer<BlockPos> reads) {
        List<BlockPos> logs = Felling.tree(level, cell, reads);
        return new Tree(logs, Felling.canopy(level, logs, reads));
    }

    // A stack lies in the box when the cell it lies in is one of the box's, wherever the box stands: aboard a ship,
    // a stack lies in the world over the deck, never among the cells the ship is kept in.
    List<Job> haul(Function<BlockPos, WorldPos> address) {
        Drops drops = new Drops();
        try {
            return haul(address, drops);
        } finally {
            drops.geometry.close();
        }
    }

    List<Job> haul(Function<BlockPos, WorldPos> address, Drops cache) {
        Set<WorldPos> held = new HashSet<>();
        AABB box = null;
        for (BlockPos cell : cells) {
            WorldPos at = address.apply(cell);
            held.add(at);
            Optional<Vec3> shown = WorldSpaces.world(level, at);
            if (shown.isPresent()) {
                AABB one = new AABB(shown.get(), shown.get());
                box = box == null ? one : box.minmax(one);
            }
        }
        if (box == null) {
            cache.geometry.close();
            cache.order.clear();
            return List.of();
        }
        List<ItemEntity> lying = level.getEntitiesOfClass(ItemEntity.class, box.inflate(1.5D),
            drop -> drop.isAlive() && !drop.getItem().isEmpty() && held.contains(WorldSpaces.at(drop)));
        Map<UUID, ItemEntity> found = new HashMap<>();
        lying.forEach(drop -> found.put(drop.getUUID(), drop));
        cache.geometry.retain(found::containsKey);
        cache.order.retainAll(found.keySet());
        cache.order.addAll(found.keySet());
        List<Job> jobs = new ArrayList<>();
        for (UUID id : cache.order) {
            ItemEntity drop = found.get(id);
            WorldPos at = WorldSpaces.at(drop);
            BlockPos cell = at.block(level);
            Optional<Stances> where;
            if (discovering) {
                where = Optional.of(Stances.WHEREVER);
            } else {
                where = cache.geometry.get(id, level, cell, () -> Reach.workableShape(cell),
                    GeometryCache.FOOTING, () -> Stances.of(level, Reach.workableCells(level, cell)));
            }
            where.ifPresent(footings -> jobs.add(new Job(
                "item:" + drop.getUUID(), new WorkSite.AtEntity(drop.getUUID(), at), cell, List.of(cell), List.of(),
                footings)));
        }
        return jobs;
    }

    // What a zone pulls when it weeds: its grass, its flowers, or both.
    static Predicate<BlockState> weeds(boolean grass, boolean flowers) {
        return state -> FarmingContent.weed(state, grass, flowers);
    }

    // A weed two tall is pulled by its lower half, which takes the upper with it.
    private static boolean weedAt(BlockState state, Predicate<BlockState> pulled) {
        return pulled.test(state) && !(state.hasProperty(DoublePlantBlock.HALF)
            && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER);
    }

    private List<BlockPos> sorted(Comparator<BlockPos> order) {
        List<BlockPos> list = new ArrayList<>(cells);
        list.sort(order);
        return list;
    }

    private WorkSite site(BlockPos cell) {
        return new WorkSite.AtBlock(WorldPos.of(level, cell));
    }

    private boolean footing(BlockPos at) {
        if (geometry == null) {
            return level.isLoaded(at) && Footing.withFeetAt(level, at);
        }
        return geometry.footing.get(at, level, at,
            () -> BlockWatch.Shape.cells(List.of(at.below(), at, at.above())), GeometryCache.FOOTING,
            () -> level.isLoaded(at) && Footing.withFeetAt(level, at));
    }

    // Everywhere a body stands in reach of the cell, from a level below it to one above.
    private Optional<Stances> stances(BlockPos target) {
        if (discovering) {
            return Optional.of(Stances.WHEREVER);
        }
        Set<BlockPos> found = new LinkedHashSet<>();
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dy = -2; dy <= 1; dy++) {
                for (int dz = -REACH; dz <= REACH; dz++) {
                    BlockPos feet = target.offset(dx, dy, dz);
                    if (Reach.withinReach(feet, target) && footed.computeIfAbsent(feet,
                            at -> footing(at))) {
                        found.add(feet);
                    }
                }
            }
        }
        return Stances.of(level, found);
    }

}

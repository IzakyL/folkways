package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.front.api.ZoneView;
import io.github.izakyl.folkways.core.world.api.Loaded;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;

/** The Creative shortcut to the same tillage and planting rules as a resident's field. */
final class FieldPrinting {

    private FieldPrinting() {
    }

    static void complete(ServerLevel level, ZoneView zone, Set<BlockPos> painted, Crop crop, Set<Cell> fence) {
        if (!(crop.block() instanceof CropBlock) && !(crop.block() instanceof SweetBerryBushBlock)
                && !(crop.habit() instanceof Habit.Tree)) {
            return;
        }
        List<BlockPos> ground = painted.stream().filter(cell -> Loaded.around(level, cell, crop.reach()))
            .filter(cell -> !Facilities.protectedAt(level, cell) && !Facilities.protectedAt(level, cell.above()))
            .sorted().toList();
        Set<BlockPos> allowed = new HashSet<>(ground);
        Tillage.Clearing clearing = new Tillage.Clearing(zone.settings().flag(FarmingContent.CLEAR_GRASS.key()),
            zone.settings().flag(FarmingContent.CLEAR_FLOWERS.key()));
        if (crop.needsFarmland()) {
            Set<BlockPos> tilled = new HashSet<>();
            for (BlockPos cell : ground) {
                BlockState state = level.getBlockState(cell);
                if (crop.canTill(level, cell, state, Tillage.PLAIN_HOE, clearing)) {
                    if (clearing.clearsForTilling(level.getBlockState(cell.above()))) {
                        level.removeBlock(cell.above(), false);
                    }
                    crop.tilled(level, cell, state, Tillage.PLAIN_HOE).ifPresent(turned -> {
                        level.setBlockAndUpdate(cell, turned);
                        tilled.add(cell);
                    });
                }
            }
            irrigate(level, ground, tilled);
        }

        Plot plot = Plot.of(zone.cells());
        Set<BlockPos> sown = new HashSet<>();
        List<BlockPos> trees = new ArrayList<>();
        int treeCount = 0;
        for (BlockPos cell : ground) {
            List<BlockPos> stand = crop.standAt(cell);
            if (!allowed.containsAll(stand) || !plot.containsAll(stand) || !crop.sowsAt(level, plot, cell)
                    || !crop.sowableAt(level, stand, sown)) {
                continue;
            }
            for (BlockPos soil : stand) {
                BlockPos base = soil.above();
                if (crop.bare(level, base) && !crop.grows(level.getBlockState(base))) {
                    BlockState state = crop.sown();
                    if (crop.block() instanceof CropBlock herb) {
                        RandomSource random = random(base);
                        state = herb.getStateForAge(random.nextInt(3) == 0
                            ? herb.getMaxAge() : random.nextInt(herb.getMaxAge()));
                    }
                    if (crop.block() instanceof SweetBerryBushBlock) {
                        state = state.setValue(SweetBerryBushBlock.AGE, random(base).nextInt(SweetBerryBushBlock.MAX_AGE + 1));
                    }
                    level.setBlockAndUpdate(base, state);
                }
                sown.add(base);
            }
            if (crop.habit() instanceof Habit.Tree) {
                treeCount++;
                if (stand.stream().noneMatch(soil -> nearFence(soil, fence))) {
                    trees.add(cell.above());
                }
            }
        }
        // Sow everything first, so a newly grown canopy doesn't change the layout of the other stands.
        // Choose roughly a third of the stands, leaving the two inner rows by the fence as saplings.
        trees.sort(Comparator.comparingInt(base -> random(base).nextInt()));
        int toGrow = Math.min(trees.size(), (treeCount + 1) / 3);
        for (BlockPos base : trees.subList(0, toGrow)) {
            RandomSource random = random(base);
            BlockState state = level.getBlockState(base);
            if (state.getBlock() instanceof SaplingBlock sapling) {
                sapling.advanceTree(level, base, state, random);
                state = level.getBlockState(base);
                if (state.getBlock() == sapling) {
                    sapling.advanceTree(level, base, state, random);
                }
            }
        }
    }

    private static boolean nearFence(BlockPos soil, Set<Cell> fence) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (fence.contains(new Cell(soil.getX() + dx, soil.getZ() + dz))) {
                    return true;
                }
            }
        }
        return false;
    }

    // Residents use the vanilla hoe and any water already present; new dry ground needs a source within the
    // vanilla farmland's four-block hydration reach. Sacrifice only newly tilled, still empty ground for it.
    private static void irrigate(ServerLevel level, List<BlockPos> ground, Set<BlockPos> tilled) {
        for (BlockPos cell : ground) {
            if (!level.getBlockState(cell).is(Blocks.FARMLAND)) {
                continue;
            }
            if (!waterNear(level, cell) && tilled.size() > 1) {
                BlockPos source = null;
                int best = Integer.MAX_VALUE;
                for (BlockPos candidate : BlockPos.betweenClosed(cell, cell.offset(4, 0, 4))) {
                    int distance = candidate.distManhattan(cell.offset(4, 0, 4));
                    if (tilled.contains(candidate) && distance < best && contained(level, candidate)) {
                        source = candidate.immutable();
                        best = distance;
                    }
                }
                if (source != null) {
                    level.setBlockAndUpdate(source, Blocks.WATER.defaultBlockState());
                    tilled.remove(source);
                }
            }
        }
        for (BlockPos cell : ground) {
            BlockState state = level.getBlockState(cell);
            if (state.is(Blocks.FARMLAND) && waterNear(level, cell)) {
                level.setBlockAndUpdate(cell, state.setValue(FarmBlock.MOISTURE, 7));
            }
        }
    }

    // A source set into a slope would run out over the ground below it, across the field's edge and its gates.
    private static boolean contained(ServerLevel level, BlockPos cell) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = cell.relative(side);
            if (!level.isLoaded(beside) || !level.getBlockState(beside).isFaceSturdy(level, beside, side.getOpposite())
                    && !level.getBlockState(beside).is(Blocks.FARMLAND) && !level.getFluidState(beside).is(FluidTags.WATER)) {
                return false;
            }
        }
        return true;
    }

    private static boolean waterNear(ServerLevel level, BlockPos cell) {
        for (BlockPos nearby : BlockPos.betweenClosed(cell.offset(-4, 0, -4), cell.offset(4, 1, 4))) {
            if (level.isLoaded(nearby) && level.getFluidState(nearby).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    private static RandomSource random(BlockPos cell) {
        return RandomSource.create(cell.asLong());
    }
}

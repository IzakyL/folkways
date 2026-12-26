package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Whether ground is clean enough for a district to build on, read column by column off the world and never kept.
 * Ground is not ready where a tree stands on it, where something other than the ground itself lies on it, where it is
 * under water, where it steps two or more blocks to a neighbour, or where a lone cell stands above or sinks below all
 * the ground about it. Neighbours count only inside the area asked about, so the edge of what is painted does not
 * read the cliff beyond it. Groundwork districts take ground from not ready to ready.
 */
public final class GroundReadiness {

    /** What keeps a column from being built on, in the order one is told before another. */
    public enum Flaw {
        WATER, TREE, DEBRIS, STEEP, UNEVEN;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** How far below the surface water is read, and filled. */
    static final int MOST_WATER = SiteGround.MAX_FOUNDATION + 2;
    /** How deep what lies on the ground is read before the column counts as built on rather than littered. */
    private static final int MOST_DEBRIS = 4;
    /** How high above the ground a trunk or a bush is looked for. */
    private static final int TREE_HEIGHT = 2;

    /**
     * One column as it stands: the height a body stands at on its natural ground, what lies on that ground and the
     * water over it, and what is wrong with it before its neighbours are asked.
     */
    record Column(int ground, Optional<Flaw> obstruction, List<BlockPos> debris, List<BlockPos> water,
            Optional<BlockPos> trunk) {
    }

    private final ServerLevel level;
    private final Predicate<Cell> inside;
    private final Map<Cell, Column> columns;
    private final java.util.function.ToIntFunction<Cell> surface;

    private GroundReadiness(ServerLevel level, Predicate<Cell> inside, Map<Cell, Column> columns,
            java.util.function.ToIntFunction<Cell> surface) {
        this.level = level;
        this.inside = inside;
        this.columns = columns;
        this.surface = surface;
    }

    /** The same readings over a narrower area, the columns read so far shared. */
    public GroundReadiness within(Predicate<Cell> narrower) {
        return new GroundReadiness(level, narrower, columns, surface);
    }

    /** Readings over an area; columns are read once each, as they are first asked about. */
    public static GroundReadiness of(ServerLevel level, Predicate<Cell> inside) {
        return of(level, inside, cell -> SiteGround.groundY(level, cell.x(), cell.z()));
    }

    static GroundReadiness of(ServerLevel level, Predicate<Cell> inside,
            java.util.function.ToIntFunction<Cell> surface) {
        return new GroundReadiness(level, inside, new HashMap<>(), surface);
    }

    public boolean inside(Cell cell) {
        return inside.test(cell);
    }

    /** What keeps the column from being built on; empty when it is ready, or its chunk is not loaded. */
    public Optional<Flaw> flaw(Cell cell) {
        if (!level.hasChunkAt(cell.x(), cell.z())) {
            return Optional.empty();
        }
        Column column = column(cell);
        if (column.obstruction().isPresent()) {
            return column.obstruction();
        }
        return shape(cell, this::height);
    }

    /** The height a body stands at on the column's natural ground. */
    public int height(Cell cell) {
        return column(cell).ground();
    }

    Column column(Cell cell) {
        return columns.computeIfAbsent(cell, this::read);
    }

    /** Whether the heights about a cell step too steeply or leave it a lone bump or pit. */
    Optional<Flaw> shape(Cell cell, java.util.function.ToIntFunction<Cell> heights) {
        int own = heights.applyAsInt(cell);
        int neighbours = 0;
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Cell next = cell.move(side);
            if (!inside.test(next) || !level.hasChunkAt(next.x(), next.z())) {
                continue;
            }
            int there = heights.applyAsInt(next);
            if (Math.abs(there - own) >= 2) {
                return Optional.of(Flaw.STEEP);
            }
            neighbours++;
            lowest = Math.min(lowest, there);
            highest = Math.max(highest, there);
        }
        if (neighbours >= 3 && (own > highest || own < lowest)) {
            return Optional.of(Flaw.UNEVEN);
        }
        return Optional.empty();
    }

    private Column read(Cell cell) {
        int x = cell.x();
        int z = cell.z();
        int surface = this.surface.applyAsInt(cell);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, surface - 1, z);
        if (level.getBlockState(at).is(Blocks.WATER)) {
            List<BlockPos> water = new ArrayList<>();
            while (water.size() < MOST_WATER && at.getY() > level.getMinBuildHeight()
                    && level.getBlockState(at).is(Blocks.WATER)) {
                water.add(at.immutable());
                at.move(0, -1, 0);
            }
            return new Column(surface, Optional.of(Flaw.WATER), List.copyOf(water), List.copyOf(water),
                Optional.empty());
        }
        Optional<BlockPos> trunk = Optional.empty();
        for (int dy = 0; dy <= TREE_HEIGHT; dy++) {
            BlockState state = level.getBlockState(new BlockPos(x, surface + dy, z));
            if (wood(state)) {
                trunk = Optional.of(new BlockPos(x, surface + dy, z));
                break;
            }
        }
        List<BlockPos> debris = new ArrayList<>();
        BlockPos feet = new BlockPos(x, surface, z);
        BlockState standing = level.getBlockState(feet);
        if (!standing.isAir() && !SiteGround.vegetation(standing) && standing.getFluidState().isEmpty()) {
            debris.add(feet);
        }
        int ground = surface;
        while (debris.size() < MOST_DEBRIS + 1 && ground - 1 > level.getMinBuildHeight()) {
            BlockPos below = new BlockPos(x, ground - 1, z);
            BlockState state = level.getBlockState(below);
            if (state.isAir() || natural(state)) {
                break;
            }
            debris.add(below);
            ground--;
        }
        boolean built = !natural(level.getBlockState(new BlockPos(x, ground - 1, z)));
        if (built) {
            // Deeper than litter: something stands here, and groundwork leaves it to whoever built it.
            debris.clear();
            ground = surface;
        }
        Optional<Flaw> obstruction = trunk.isPresent() ? Optional.of(Flaw.TREE)
            : built || !debris.isEmpty() ? Optional.of(Flaw.DEBRIS) : Optional.empty();
        return new Column(ground, obstruction, List.copyOf(debris), List.of(), trunk);
    }

    /** A trunk, a bush or a giant mushroom: what felling takes away. */
    static boolean wood(BlockState state) {
        return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || state.is(Blocks.MUSHROOM_STEM)
            || state.is(Blocks.BROWN_MUSHROOM_BLOCK) || state.is(Blocks.RED_MUSHROOM_BLOCK);
    }

    /** The ground itself, as a site is dug into: soil, sand or stone, never wood or something placed. */
    static boolean natural(BlockState state) {
        if (state.is(Blocks.DIRT_PATH) || state.is(Blocks.FARMLAND)) {
            return true;
        }
        return state.is(SiteGround.REPLACEABLE) && !wood(state) && !state.hasBlockEntity()
            && !state.is(BlockTags.REPLACEABLE) && !state.is(BlockTags.FLOWERS) && !state.is(BlockTags.SAPLINGS)
            && state.getFluidState().isEmpty();
    }
}

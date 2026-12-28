package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.GameBounds;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictKind;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Lot;
import io.github.izakyl.folkways.core.build.district.DistrictReach;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.FieldFence;
import io.github.izakyl.folkways.core.build.district.SiteGround;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.Gait;
import io.github.izakyl.folkways.core.world.api.Footing;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Joins building thresholds and field gates to the road, in the same order as their construction. */
final class DistrictApproach {

    private DistrictApproach() {
    }

    record Route(List<BlockPos> path, BlockPos street) {

        boolean paved(ServerLevel level) {
            return path.stream().allMatch(at -> level.getBlockState(at.below()).is(Gait.FAST_WALK));
        }
    }

    static Optional<Rounds.Once.Drafted> add(ServerLevel level, Rounds.Once.Drafted draft, Lot lot,
            List<BlockPos> ground, List<BlockPos> streets, DistrictKind kind) {
        ResourceLocation material = ResourceLocation.tryParse(kind.fixed().getString("surface"));
        if (material == null || !BuiltInRegistries.BLOCK.containsKey(material)) {
            return Optional.of(draft);
        }
        Map<BlockPos, BlueprintBlock> drawn = new HashMap<>();
        draft.blueprint().blocks().forEach(block -> drawn.put(block.worldPos(draft.corner()), block));
        Map<Cell, Integer> heights = new HashMap<>();
        ground.forEach(at -> heights.put(column(at), at.getY()));
        List<BlockPos> doors = drawn.entrySet().stream().filter(entry -> {
            BlockState state = entry.getValue().state();
            return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
        }).map(Map.Entry::getKey).sorted(Comparator.comparingInt((BlockPos at) -> at.getY())
            .thenComparingInt(at -> -along(at, lot.facing())).thenComparing(BlockPos::compareTo)).toList();
        if (doors.isEmpty()) {
            return Optional.of(draft);
        }
        // Upper-storey doors and back doors are not the front entrance. A double door can be reached at either leaf.
        BlockPos front = doors.get(0);
        List<BlockPos> targets = doors.stream().filter(at -> at.getY() == front.getY()
            && along(at, lot.facing()) == along(front, lot.facing()))
            .map(at -> at.relative(lot.facing()))
            .flatMap(at -> java.util.stream.Stream.of(at, at.above(), at.below())).toList();
        Route route = route(level, drawn, heights, streets, targets, false);
        if (route == null) {
            // The terrace or the street can stand a little higher or lower than the yard. Ease that last step
            // through the verge rather than changing the house or its entrance stairs.
            route = route(level, drawn, heights, streets, targets, true);
        }
        if (route == null || route.path().isEmpty()) {
            return Optional.empty();
        }
        return pave(level, draft, drawn, heights, route, BuiltInRegistries.BLOCK.get(material).defaultBlockState());
    }

    static Route fieldGate(ServerLevel level, Colony colony, District district, FieldFence.Gate gate) {
        Cell outside = gate.at().move(gate.outward());
        BlockPos start = DistrictReach.stance(level, outside);
        List<BlockPos> lane = new ArrayList<>();
        Set<Cell> kept = FieldFence.kept(level, colony, district);
        Set<Cell> ring = FieldFence.ring(district);
        Cell inside = gate.at();
        for (int depth = 1; depth <= 2; depth++) {
            inside = inside.move(gate.outward().getOpposite());
            if (kept.contains(inside) && !ring.contains(inside)) {
                lane.add(district.stance(level, inside));
            }
        }
        // A way's whole right of way counts as its road: its verges and grading are its own work, and paving
        // into them would only collide with that work while the way is still being laid.
        Set<Cell> roads = new HashSet<>(Districts.roads(colony, level));
        Districts.all(colony).stream().filter(other -> other.dimension().equals(district.dimension()))
            .filter(other -> io.github.izakyl.folkways.core.build.district.DistrictKinds.find(other.kind())
                .map(kind -> kind.layer() == DistrictKind.Layer.RIGHT_OF_WAY).orElse(false))
            .forEach(other -> roads.addAll(other.floorCells()));
        if (roads.contains(outside) || level.getBlockState(start.below()).is(Gait.FAST_WALK)) {
            return new Route(List.copyOf(lane), start);
        }
        Set<Cell> floor = district.floorCells();
        Set<Cell> occupied = new HashSet<>();
        Districts.all(colony).stream().filter(other -> other.dimension().equals(district.dimension()))
            .forEach(other -> occupied.addAll(other.floorCells()));
        Map<Cell, Integer> heights = new HashMap<>();
        List<BlockPos> streets = new ArrayList<>();
        // Do not run the approach along the field edge: its paving would suggest extra gates.
        int reach = 32;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach + Math.abs(dx); dz <= reach - Math.abs(dx); dz++) {
                Cell cell = new Cell(outside.x() + dx, outside.z() + dz);
                if (!level.hasChunkAt(cell.x(), cell.z()) || occupied.contains(cell) && !roads.contains(cell)) {
                    continue;
                }
                BlockPos at = DistrictReach.stance(level, cell);
                if (Math.abs(at.getY() - start.getY()) > reach) {
                    continue;
                }
                if (roads.contains(cell) || level.getBlockState(at.below()).is(Gait.FAST_WALK)) {
                    streets.add(at);
                } else if (cell.equals(outside) || Direction.Plane.HORIZONTAL.stream()
                        .noneMatch(side -> floor.contains(cell.move(side)))) {
                    heights.put(cell, at.getY());
                }
            }
        }
        if (!streets.isEmpty()) {
            streets.sort(Comparator.naturalOrder());
            Route route = route(level, Map.of(), heights, streets, List.of(start), false);
            if (route == null) {
                route = route(level, Map.of(), heights, streets, List.of(start), true);
            }
            if (route != null && route.path().size() <= reach) {
                lane.addAll(route.path());
                return new Route(List.copyOf(lane), route.street());
            }
        }
        return new Route(List.copyOf(lane), start);
    }

    static Optional<Rounds.Once.Drafted> addFieldGate(ServerLevel level, Rounds.Once.Drafted draft,
            List<BlockPos> path, BlockPos street) {
        if (path.isEmpty()) {
            return Optional.of(draft);
        }
        Map<BlockPos, BlueprintBlock> drawn = new HashMap<>();
        draft.blueprint().blocks().forEach(block -> drawn.put(block.worldPos(draft.corner()), block));
        Map<Cell, Integer> heights = new HashMap<>();
        path.forEach(at -> heights.put(column(at), DistrictReach.stance(level, column(at)).getY()));
        return pave(level, draft, drawn, heights, new Route(path, street), Blocks.DIRT_PATH.defaultBlockState());
    }

    private static Optional<Rounds.Once.Drafted> pave(ServerLevel level, Rounds.Once.Drafted draft,
            Map<BlockPos, BlueprintBlock> drawn, Map<Cell, Integer> heights, Route route, BlockState paving) {
        for (BlockPos at : route.path()) {
            BlockPos below = at.below();
            // Keep the veranda, threshold and stair treads exactly as the pattern drew them.
            if (!drawn.containsKey(below)) {
                drawn.put(below, new BlueprintBlock(below.subtract(draft.corner()), paving));
                int surface = heights.get(column(at));
                if (at.getY() > surface) {
                    BlockPos support = at.below(2);
                    if (!drawn.containsKey(support) && !Footing.holdsAbove(level, support)) {
                        drawn.put(support, new BlueprintBlock(support.subtract(draft.corner()), paving));
                    }
                }
                for (BlockPos clear : List.of(at, at.above())) {
                    if (!drawn.containsKey(clear) && !level.getBlockState(clear).isAir()) {
                        drawn.put(clear, new BlueprintBlock(clear.subtract(draft.corner()),
                            Blocks.AIR.defaultBlockState()));
                    }
                }
            }
        }
        BlockPos corner = drawn.keySet().stream().reduce(draft.corner(), GameBounds::min);
        BlockPos shift = draft.corner().subtract(corner);
        var blocks = drawn.values().stream().map(block -> new BlueprintBlock(block.offset().offset(shift),
            block.state(), block.data())).toList();
        var volume = BlueprintVolume.around(blocks.stream().map(BlueprintBlock::offset).toList());
        if (volume.isEmpty()) {
            return Optional.empty();
        }
        Blueprint original = draft.blueprint();
        var blueprint = new Blueprint(original.id(), original.name(), blocks, original.unloaded(),
            original.joints().stream().map(joint -> joint.moved(shift)).toList(), volume.get(),
            original.createdGameTime(), original.confirmed(), original.missing());
        Map<String, List<BlockPos>> marks = new HashMap<>(draft.marks().moved(shift).cells());
        marks.put("district:approach", route.path().stream().map(at -> at.subtract(corner)).toList());
        marks.put("district:approach_street", List.of(route.street().subtract(corner)));
        return Optional.of(new Rounds.Once.Drafted(blueprint, corner, new Marks(marks)));
    }

    private static Route route(ServerLevel level, Map<BlockPos, BlueprintBlock> drawn, Map<Cell, Integer> heights,
            List<BlockPos> streets, List<BlockPos> targets, boolean grade) {
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        var queue = new ArrayDeque<BlockPos>();
        for (BlockPos street : streets) {
            parent.put(street, street);
            queue.add(street);
        }
        while (!queue.isEmpty()) {
            BlockPos at = queue.remove();
            if (targets.contains(at)) {
                List<BlockPos> path = new ArrayList<>();
                while (!at.equals(parent.get(at))) {
                    path.add(at);
                    at = parent.get(at);
                }
                return new Route(List.copyOf(path), at);
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos beside = at.relative(side);
                Integer height = heights.get(column(beside));
                if (height == null) {
                    continue;
                }
                for (int dy : new int[]{0, 1, -1}) {
                    BlockPos next = beside.above(dy);
                    if (!parent.containsKey(next) && (stands(level, drawn, next)
                            || grade && fits(level, drawn, next, height))) {
                        parent.put(next, at);
                        queue.add(next);
                    }
                }
            }
        }
        return null;
    }

    private static Cell column(BlockPos at) {
        return new Cell(at.getX(), at.getZ());
    }

    private static int along(BlockPos at, Direction facing) {
        return at.getX() * facing.getStepX() + at.getZ() * facing.getStepZ();
    }

    private static boolean stands(ServerLevel level, Map<BlockPos, BlueprintBlock> drawn, BlockPos at) {
        return clear(level, drawn, at) && clear(level, drawn, at.above()) && supports(level, drawn, at.below());
    }

    private static boolean clear(ServerLevel level, Map<BlockPos, BlueprintBlock> drawn, BlockPos at) {
        BlueprintBlock block = drawn.get(at);
        return block == null ? Footing.isPassable(level, at) && level.getFluidState(at).isEmpty()
            : block.state().getCollisionShape(level, at).isEmpty() && block.state().getFluidState().isEmpty();
    }

    private static boolean supports(ServerLevel level, Map<BlockPos, BlueprintBlock> drawn, BlockPos at) {
        BlueprintBlock block = drawn.get(at);
        if (block == null) {
            return Footing.holdsAbove(level, at);
        }
        BlockState state = block.state();
        var shape = state.getCollisionShape(level, at);
        return !Footing.forbidsStandingAbove(state) && !shape.isEmpty()
            && shape.max(Direction.Axis.Y) >= 0.5 && shape.max(Direction.Axis.Y) <= 1.0;
    }

    private static boolean fits(ServerLevel level, Map<BlockPos, BlueprintBlock> drawn, BlockPos at, int height) {
        if (Math.abs(at.getY() - height) > 1 || drawn.containsKey(at.below())
                || !SiteGround.replaceable(level, at.below(), false)) {
            return false;
        }
        for (BlockPos cell : List.of(at, at.above())) {
            BlueprintBlock block = drawn.get(cell);
            if (block != null ? !block.state().isAir() : !SiteGround.replaceable(level, cell, false)) {
                return false;
            }
        }
        return at.getY() <= height || !drawn.containsKey(at.below(2))
            || supports(level, drawn, at.below(2));
    }
}

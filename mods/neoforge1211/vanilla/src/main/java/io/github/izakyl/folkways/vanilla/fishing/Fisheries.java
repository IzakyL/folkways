package io.github.izakyl.folkways.vanilla.fishing;

import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.front.api.FrontView;
import io.github.izakyl.folkways.core.front.api.ZoneView;
import io.github.izakyl.folkways.vanilla.world.GeometryCache;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

final class Fisheries {

    static final int BITE_MIN_TICKS = 100;
    static final int BITE_MAX_TICKS = 600;

    private static final int OPEN_WATER_RADIUS = 3;
    private static final double REACH_SQR = Reach.PLAYER_BLOCK_REACH * Reach.PLAYER_BLOCK_REACH;

    private static final long WATER = Interests.register("fishery_water",
        state -> state.getFluidState().is(FluidTags.WATER));
    private final GeometryCache<UUID, Optional<Spot>> geometry = new GeometryCache<>();

    void close() {
        geometry.close();
    }

    Map<UUID, Spot> waters(FrontView front, List<ColonyView> views) {
        Map<UUID, Spot> found = new LinkedHashMap<>();
        Set<UUID> active = new HashSet<>();
        Set<WorldPos> named = new LinkedHashSet<>();
        for (ColonyView colony : views) {
            for (ZoneView zone : front.zonesIn(colony.level())) {
                if (!zone.delegation().equals(FishingContent.FISHERY)) {
                    continue;
                }
                active.add(zone.id());
                geometry.get(zone.id(), colony.level(), zone.cells(),
                    () -> dependencies(zone), GeometryCache.FOOTING | WATER | Interests.FLUID | Interests.NON_AIR,
                    () -> spotIn(colony.level(), zone))
                    .map(spot -> new Spot(spot.water(), spot.stances(), bite(colony.level().getRandom())))
                    .filter(spot -> named.add(spot.water()))
                    .ifPresent(spot -> found.put(zone.id(), spot));
            }
        }
        geometry.retain(active::contains);
        return Map.copyOf(found);
    }

    // Prefer water several blocks from every bank, while keeping the fisher at the nearest dry footing.
    // Small pools retain the nearest cast.
    private static Optional<Spot> spotIn(ServerLevel level, ZoneView zone) {
        Set<BlockPos> footings = footingsOf(level, zone);
        if (footings.isEmpty()) {
            return Optional.empty();
        }
        return spotIn(level, footings, OPEN_WATER_RADIUS)
            .or(() -> spotIn(level, footings, 2))
            .or(() -> spotIn(level, footings, 0));
    }

    private static Optional<Spot> spotIn(ServerLevel level, Set<BlockPos> footings, int bankDistance) {
        Set<BlockPos> seen = new HashSet<>();
        for (List<BlockPos> ring : RINGS) {
            List<BlockPos> waters = new ArrayList<>();
            for (BlockPos feet : footings) {
                for (BlockPos offset : ring) {
                    BlockPos cell = feet.offset(offset);
                    if (seen.add(cell) && surface(level, cell) && openWater(level, cell, bankDistance)) {
                        waters.add(cell);
                    }
                }
            }
            waters.sort(Comparator.comparingLong(BlockPos::asLong));
            for (BlockPos water : waters) {
                Set<BlockPos> from = new LinkedHashSet<>();
                double nearest = Double.POSITIVE_INFINITY;
                for (BlockPos feet : footings) {
                    double distance = feet.distSqr(water);
                    if (distance == 0 || distance > nearest
                            || !Reach.withinReach(feet, water) || !clearCast(level, feet, water)) {
                        continue;
                    }
                    if (distance < nearest) {
                        from.clear();
                        nearest = distance;
                    }
                    from.add(feet);
                }
                Optional<Stances> cast = Stances.of(level, from);
                if (cast.isPresent()) {
                    return Optional.of(new Spot(WorldPos.of(level, water), cast.get(), 0));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean openWater(ServerLevel level, BlockPos water, int bankDistance) {
        for (BlockPos offset : SHORE_OFFSETS) {
            if (offset.distSqr(BlockPos.ZERO) < bankDistance * bankDistance) {
                BlockPos cell = water.offset(offset);
                if (!level.isLoaded(cell) || !level.getFluidState(cell).is(FluidTags.WATER)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean surface(ServerLevel level, BlockPos cell) {
        return !level.isOutsideBuildHeight(cell) && !level.isOutsideBuildHeight(cell.above())
            && level.isLoaded(cell) && level.getFluidState(cell).is(FluidTags.WATER)
            && level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()
            && level.getBlockState(cell.above()).isAir();
    }

    private static boolean clearCast(ServerLevel level, BlockPos feet, BlockPos water) {
        Vec3 eye = Vec3.atBottomCenterOf(feet).add(0, Reach.EYE_HEIGHT, 0);
        Vec3 surface = Vec3.atBottomCenterOf(water).add(0, level.getFluidState(water).getHeight(level, water), 0);
        return level.clip(new ClipContext(eye, surface, ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    private static BlockWatch.Shape dependencies(ZoneView zone) {
        Set<BlockPos> cells = new HashSet<>();
        Set<BlockPos> waters = new HashSet<>();
        for (BlockPos mark : zone.cells()) {
            for (BlockPos feet : List.of(mark, mark.above())) {
                cells.add(feet.below());
                cells.add(feet);
                cells.add(feet.above());
                for (List<BlockPos> ring : RINGS) {
                    for (BlockPos offset : ring) {
                        BlockPos water = feet.offset(offset);
                        waters.add(water);
                        cells.add(water);
                        // The ray starts at eye height, so it may pass above the water search ball.
                        cells.add(water.above());
                        cells.add(water.above(2));
                    }
                }
            }
        }
        for (BlockPos water : waters) {
            for (BlockPos offset : SHORE_OFFSETS) {
                cells.add(water.offset(offset));
            }
        }
        return BlockWatch.Shape.cells(cells);
    }

    // All horizontal neighbours closer than the preferred distance to a bank, including diagonals.
    private static final List<BlockPos> SHORE_OFFSETS = shoreOffsets();

    private static List<BlockPos> shoreOffsets() {
        List<BlockPos> offsets = new ArrayList<>();
        for (int dx = 1 - OPEN_WATER_RADIUS; dx < OPEN_WATER_RADIUS; dx++) {
            for (int dz = 1 - OPEN_WATER_RADIUS; dz < OPEN_WATER_RADIUS; dz++) {
                if (dx * dx + dz * dz < OPEN_WATER_RADIUS * OPEN_WATER_RADIUS) {
                    offsets.add(new BlockPos(dx, 0, dz));
                }
            }
        }
        return List.copyOf(offsets);
    }

    // Every step from a footing to water within reach, measured from the bottom of the feet to the middle of the
    // water, gathered into rings of equal reach, nearest ring first.
    private static final List<List<BlockPos>> RINGS = rings();

    private static List<List<BlockPos>> rings() {
        int span = Mth.ceil(Reach.PLAYER_BLOCK_REACH);
        Map<Double, List<BlockPos>> byReach = new TreeMap<>();
        for (int dx = -span; dx <= span; dx++) {
            for (int dy = -span; dy <= span; dy++) {
                for (int dz = -span; dz <= span; dz++) {
                    double reach = dx * dx + (dy + 0.5) * (dy + 0.5) + dz * dz;
                    if (reach <= REACH_SQR) {
                        byReach.computeIfAbsent(reach, key -> new ArrayList<>()).add(new BlockPos(dx, dy, dz));
                    }
                }
            }
        }
        return byReach.values().stream().map(List::copyOf).toList();
    }

    private static Set<BlockPos> footingsOf(ServerLevel level, ZoneView zone) {
        List<BlockPos> marked = new ArrayList<>(zone.cells());
        marked.sort(Comparator.comparingLong(BlockPos::asLong));
        Set<BlockPos> found = new LinkedHashSet<>();
        for (BlockPos cell : marked) {
            admit(level, cell, found);
            admit(level, cell.above(), found);
        }
        return found;
    }

    private static void admit(ServerLevel level, BlockPos feet, Set<BlockPos> found) {
        if (level.isLoaded(feet) && Footing.withFeetAt(level, feet)
                && level.getFluidState(feet).isEmpty() && level.getFluidState(feet.above()).isEmpty()) {
            found.add(feet.immutable());
        }
    }

    private static int bite(RandomSource random) {
        return BITE_MIN_TICKS + random.nextInt(BITE_MAX_TICKS - BITE_MIN_TICKS + 1);
    }

}

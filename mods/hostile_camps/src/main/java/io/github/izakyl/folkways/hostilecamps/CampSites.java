package io.github.izakyl.folkways.hostilecamps;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.build.district.SiteGround;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public final class CampSites {
    public static final int MAX_SLOPE = SiteGround.MAX_SLOPE;
    public static final int MAX_FOUNDATION = SiteGround.MAX_FOUNDATION;
    public static final TagKey<Block> CAMP_REPLACEABLE = TagKey.create(Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath(FolkwaysHostileCampsMod.ID, "camp_replaceable"));
    // Growth standing on the ground: trees, plants and mushrooms are cleared rather than built around.
    public static final TagKey<Block> CAMP_VEGETATION = TagKey.create(Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath(FolkwaysHostileCampsMod.ID, "camp_vegetation"));
    // How far a tree rising out of a camp's box is followed up and cut down.
    static final int MAX_CANOPY = 32;

    private CampSites() {
    }

    /** The bounding box includes the drawn module and its overhead clearance, but excludes foundations. */
    public record Site(BlockPos origin, int floorY, Rotation rotation, Mirror mirror, BoundingBox boundingBox) {
        public Site {
            origin = origin.immutable();
        }
    }

    /** Searches square rings around the module origin, without loading chunks or changing blocks. */
    public static Optional<Site> find(ServerLevel level, BlockPos center, CampModule module,
        Rotation rotation, Mirror mirror, int searchRadius, RandomSource random) {
        return find(level, center, module, rotation, mirror, searchRadius, random, List.of());
    }

    public static Optional<Site> find(ServerLevel level, BlockPos center, CampModule module,
        Rotation rotation, Mirror mirror, int searchRadius, RandomSource random, List<BoundingBox> excluded) {
        return find(level, center, module, rotation, mirror, searchRadius, random, excluded, 0,
            level::hasChunkAt, box -> true);
    }

    static Optional<Site> find(ServerLevel level, BlockPos center, CampModule module,
        Rotation rotation, Mirror mirror, int searchRadius, RandomSource random, List<BoundingBox> excluded,
        int minClaimDistance, Predicate<BlockPos> loaded, Predicate<BoundingBox> allowed) {
        if (searchRadius < 0 || minClaimDistance < 0) {
            throw new IllegalArgumentException("Camp search radius and claim distance must be nonnegative");
        }
        Set<BlockPos> claimed = new HashSet<>();
        long reach = (long) searchRadius + Math.max(module.size().getX(), module.size().getZ()) + minClaimDistance;
        // Area.covered avoids copying an entire large claim before filtering its cells.
        for (var colony : Colonies.all(level.getServer())) {
            for (var claim : colony.claims()) {
                var cells = claim.what() instanceof Claimed.Area area ? area.covered() : claim.what().cells();
                for (var cell : cells) {
                    WorldSpaces.storage(level, cell).filter(pos -> Math.abs((long) pos.getX() - center.getX()) <= reach
                        && Math.abs((long) pos.getZ() - center.getZ()) <= reach)
                        .ifPresent(pos -> claimed.add(pos.immutable()));
                }
            }
        }
        Predicate<BoundingBox> fits = box -> allowed.test(box)
            && excluded.stream().noneMatch(other -> !separated(box, other))
            && (minClaimDistance == 0 || claimed.stream().noneMatch(pos -> horizontalDistanceSquared(box, pos)
                < (double) minClaimDistance * minClaimDistance));
        Optional<Site> first = candidate(level, center, module, rotation, mirror, claimed, loaded, fits);
        if (first.isPresent()) {
            return first;
        }
        for (int radius = 1; radius <= searchRadius; radius++) {
            int count = radius * 8;
            int start = random.nextInt(count);
            for (int step = 0; step < count; step++) {
                int index = (start + step) % count;
                int side = index / (2 * radius);
                int along = index % (2 * radius);
                BlockPos at = switch (side) {
                    case 0 -> center.offset(-radius + along, 0, -radius);
                    case 1 -> center.offset(radius, 0, -radius + along);
                    case 2 -> center.offset(radius - along, 0, radius);
                    default -> center.offset(-radius, 0, radius - along);
                };
                Optional<Site> found = candidate(level, at, module, rotation, mirror, claimed, loaded, fits);
                if (found.isPresent()) {
                    return found;
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<Site> candidate(ServerLevel level, BlockPos at, CampModule module,
        Rotation rotation, Mirror mirror, Set<BlockPos> claimed,
        Predicate<BlockPos> loaded, Predicate<BoundingBox> fits) {
        BoundingBox footprint = module.bounds(at, rotation, mirror);
        if (!fits.test(footprint)) {
            return Optional.empty();
        }
        // Check every column before any heightmap lookup, which could otherwise load a chunk.
        for (int x = footprint.minX(); x <= footprint.maxX(); x++) {
            for (int z = footprint.minZ(); z <= footprint.maxZ(); z++) {
                if (!loaded.test(new BlockPos(x, at.getY(), z)) || !level.hasChunkAt(x, z)) {
                    return Optional.empty();
                }
            }
        }
        Map<Integer, Integer> heights = new TreeMap<>();
        int low = Integer.MAX_VALUE;
        int high = Integer.MIN_VALUE;
        for (int x = footprint.minX(); x <= footprint.maxX(); x++) {
            for (int z = footprint.minZ(); z <= footprint.maxZ(); z++) {
                int y = groundY(level, x, z);
                low = Math.min(low, y);
                high = Math.max(high, y);
                if (high - low > MAX_SLOPE) {
                    return Optional.empty();
                }
                heights.merge(y, 1, Integer::sum);
            }
        }
        int floorY = low;
        int most = 0;
        // TreeMap visits lower heights first, so ties keep the lower floor.
        for (var height : heights.entrySet()) {
            if (height.getValue() > most) {
                floorY = height.getKey();
                most = height.getValue();
            }
        }
        // groundY is the first free cell. Set dry floors into the turf, leaving at most a one-block
        // step to either bank on a slope. Piers instead start above the water and descend through it.
        if (!module.shallowWater()) {
            floorY = Math.clamp(floorY - 1, high - 2, low);
        }
        BlockPos origin = new BlockPos(at.getX(), floorY, at.getZ());
        BoundingBox box = module.bounds(origin, rotation, mirror);
        box = new BoundingBox(box.minX(), floorY, box.minZ(), box.maxX(),
            box.maxY() + module.clearance(), box.maxZ());
        if (floorY - 1 < level.getMinBuildHeight() || box.maxY() >= level.getMaxBuildHeight()) {
            return Optional.empty();
        }
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(),
            box.maxX(), box.maxY(), box.maxZ())) {
            if (!replaceable(level, pos, module.shallowWater()) || claimed.contains(pos)) {
                return Optional.empty();
            }
        }
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                if (!foundationFits(level, new BlockPos(x, floorY - 1, z), claimed, module.shallowWater())) {
                    return Optional.empty();
                }
            }
        }
        return Optional.of(new Site(origin, floorY, rotation, mirror, box));
    }

    static boolean separated(BoundingBox first, BoundingBox second) {
        return (long) first.maxX() + 2 < second.minX() || (long) second.maxX() + 2 < first.minX()
            || (long) first.maxZ() + 2 < second.minZ() || (long) second.maxZ() + 2 < first.minZ();
    }

    private static double horizontalDistanceSquared(BoundingBox box, BlockPos pos) {
        double dx = Math.max(0L, Math.max((long) box.minX() - pos.getX(), (long) pos.getX() - box.maxX()));
        double dz = Math.max(0L, Math.max((long) box.minZ() - pos.getZ(), (long) pos.getZ() - box.maxZ()));
        return dx * dx + dz * dz;
    }

    private static boolean foundationFits(ServerLevel level, BlockPos top, Set<BlockPos> claimed,
            boolean shallowWater) {
        return SiteGround.foundationFits(level, top, claimed, shallowWater, CAMP_REPLACEABLE);
    }

    static int groundY(ServerLevel level, int x, int z) {
        return SiteGround.groundY(level, x, z, CAMP_VEGETATION);
    }

    static boolean vegetation(BlockState state) {
        return SiteGround.vegetation(state, CAMP_VEGETATION);
    }

    private static boolean replaceable(ServerLevel level, BlockPos pos, boolean shallowWater) {
        return SiteGround.replaceable(level, pos, shallowWater, CAMP_REPLACEABLE);
    }
}

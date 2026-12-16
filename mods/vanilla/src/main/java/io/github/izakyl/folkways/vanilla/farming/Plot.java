package io.github.izakyl.folkways.vanilla.farming;

import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;

// The cells a field covers, with the box around them for where a cell sits in its rows.
record Plot(Set<BlockPos> cells, int minX, int minZ, int width, int depth) {

    // A crop that stands in the way is sown in single rows with a row left bare between them, so every stalk
    // borders an aisle a body can walk out by.
    private static final int AISLE_EVERY = 2;
    private static final int AISLE = 1;

    static Plot of(Set<BlockPos> cells) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (BlockPos cell : cells) {
            minX = Math.min(minX, cell.getX());
            minZ = Math.min(minZ, cell.getZ());
            maxX = Math.max(maxX, cell.getX());
            maxZ = Math.max(maxZ, cell.getZ());
        }
        return cells.isEmpty()
            ? new Plot(cells, 0, 0, 0, 0)
            : new Plot(cells, minX, minZ, maxX - minX + 1, maxZ - minZ + 1);
    }

    List<BlockPos> standAt(LevelReader level, Crop crop, BlockPos ground) {
        List<BlockPos> stand = crop.standAt(ground);
        return containsAll(stand) && crop.sowsAt(level, this, ground) ? stand : List.of();
    }

    boolean containsAll(Iterable<BlockPos> stand) {
        for (BlockPos ground : stand) {
            if (!cells.contains(ground)) {
                return false;
            }
        }
        return true;
    }

    // Every cell beside this one is in the plot too.
    boolean inside(BlockPos ground) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (!cells.contains(ground.relative(side))) {
                return false;
            }
        }
        return true;
    }

    // The aisles run the long way, so there are as few of them as can be.
    boolean aisle(BlockPos ground) {
        int across = width <= depth ? ground.getX() - minX : ground.getZ() - minZ;
        return across % AISLE_EVERY == AISLE;
    }
}

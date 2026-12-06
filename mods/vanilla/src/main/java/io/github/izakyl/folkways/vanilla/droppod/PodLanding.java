package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Comparator;
import java.util.Optional;
import java.util.stream.StreamSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

final class PodLanding {
    private PodLanding() {
    }

    private static boolean standing(ServerLevel level, BlockPos cell) {
        return level.hasChunkAt(cell) && level.isEmptyBlock(cell) && level.isEmptyBlock(cell.above())
            && !level.getBlockState(cell.below()).getCollisionShape(level, cell.below()).isEmpty();
    }

    private static Optional<BlockPos> beside(ServerLevel level, BlockPos centre, int range) {
        return StreamSupport.stream(BlockPos.betweenClosed(centre.offset(-range, -1, -range),
            centre.offset(range, range, range)).spliterator(), false)
            .filter(cell -> cell.getX() != centre.getX() || cell.getZ() != centre.getZ())
            .filter(cell -> standing(level, cell)).map(BlockPos::immutable)
            .min(Comparator.comparingDouble(cell -> cell.distSqr(centre)));
    }

    static Optional<BlockPos> supplyCell(ServerLevel level, Vec3 point) {
        for (var frame : WorldSpaces.frames(level)) {
            var local = BlockPos.containing(frame.toLocal(point));
            if (frame.bounds().filter(box -> box.inflatedBy(2).isInside(local)).isEmpty()) continue;
            var cell = supplyCell(level, frame.storage(local), true);
            if (cell.isPresent()) return cell;
        }
        BlockPos centre = BlockPos.containing(point);
        return supplyCell(level, centre, true).or(() -> supplyCell(level, centre, false));
    }

    private static Optional<BlockPos> supplyCell(ServerLevel level, BlockPos centre, boolean supported) {
        return StreamSupport.stream(BlockPos.betweenClosed(centre.offset(-4, -1, -4),
            centre.offset(4, 4, 4)).spliterator(), false)
            .filter(cell -> level.hasChunkAt(cell) && !level.isOutsideBuildHeight(cell)
                && !level.isOutsideBuildHeight(cell.above())
                && level.getBlockState(cell).canBeReplaced() && level.getBlockState(cell.above()).canBeReplaced())
            .filter(cell -> !supported || !level.getBlockState(cell.below()).getCollisionShape(level, cell.below()).isEmpty())
            .map(BlockPos::immutable).min(Comparator.comparingDouble(cell -> cell.distSqr(centre)));
    }

    static Vec3 safe(ServerLevel level, Vec3 point) {
        // Consider the actual storage cells of a hull, not the empty world cells at its rendered position.
        for (var frame : WorldSpaces.frames(level)) {
            var local = BlockPos.containing(frame.toLocal(point));
            if (frame.bounds().filter(box -> box.inflatedBy(2).isInside(local)).isEmpty()) continue;
            var standing = beside(level, frame.storage(local), 4);
            if (standing.isPresent()) {
                return frame.toWorld(Vec3.atBottomCenterOf(frame.local(standing.get())));
            }
        }
        return beside(level, BlockPos.containing(point), 4).map(Vec3::atBottomCenterOf)
            .orElseGet(() -> Vec3.atBottomCenterOf(level.getSharedSpawnPos()));
    }
}

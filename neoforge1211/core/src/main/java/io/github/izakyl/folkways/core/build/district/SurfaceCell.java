package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import it.unimi.dsi.fastutil.HashCommon;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

public record SurfaceCell(BlockPos block, Direction face) implements Comparable<SurfaceCell> {

    public SurfaceCell {
        block = block.immutable();
    }

    /**
     * Whether this is the top of what it lies on: the only faces a field or groundwork keeps of what its brush
     * covers, the walls of steps and the sides of trees going with no ground of their own.
     */
    public boolean floor() {
        return face == Direction.UP;
    }

    public Cell column() {
        return new Cell(block.getX(), block.getZ());
    }

    public int x() {
        return block.getX();
    }

    public int z() {
        return block.getZ();
    }

    @Override
    public int hashCode() {
        return Long.hashCode(HashCommon.mix(block.asLong())) ^ face.ordinal();
    }

    @Override
    public int compareTo(SurfaceCell other) {
        int order = block.compareTo(other.block);
        return order == 0 ? face.compareTo(other.face) : order;
    }

    /**
     * The face a ray first strikes that is a surface at all: grass, flowers and water let it through to the ground
     * under them, since a face of theirs is no surface a line can find its way to or from.
     */
    public static Optional<SurfaceCell> struck(Level level, Vec3 from, Vec3 to, @Nullable Entity looker) {
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
            looker == null ? CollisionContext.empty() : CollisionContext.of(looker)));
        return hit.getType() == HitResult.Type.BLOCK
            ? Optional.of(new SurfaceCell(hit.getBlockPos(), hit.getDirection())) : Optional.empty();
    }

    public boolean exposed(Level level) {
        return level.hasChunkAt(block) && !level.getBlockState(block).getCollisionShape(level, block).isEmpty()
            && level.getBlockState(block.relative(face)).getCollisionShape(level, block.relative(face)).isEmpty();
    }

    public Set<SurfaceCell> neighbors(Level level) {
        Set<SurfaceCell> result = new HashSet<>();
        for (Direction side : Direction.values()) {
            if (side.getAxis() == face.getAxis()) {
                continue;
            }
            BlockPos beside = block.relative(side);
            BlockPos outside = beside.relative(face);
            for (SurfaceCell next : new SurfaceCell[]{
                new SurfaceCell(outside, side.getOpposite()), new SurfaceCell(beside, face),
                new SurfaceCell(block, side)}) {
                if (next.exposed(level)) {
                    result.add(next);
                    break;
                }
            }
        }
        return result;
    }

    /** A round dab, following connected exposed faces within its radius. */
    public Set<SurfaceCell> roundBrush(Level level, int size) {
        Set<SurfaceCell> seen = new HashSet<>();
        var pending = new ArrayDeque<SurfaceCell>();
        pending.add(this);
        seen.add(this);
        while (!pending.isEmpty()) {
            for (SurfaceCell next : pending.remove().neighbors(level)) {
                if (withinBrush(next, size) && seen.add(next)) {
                    pending.add(next);
                }
            }
        }
        return seen;
    }

    private boolean withinBrush(SurfaceCell other, int size) {
        // Use doubled face-centre coordinates to include half-block offsets on folded surfaces.
        int dx = 2 * (other.x() - x()) + other.face.getStepX() - face.getStepX();
        int dy = 2 * (other.block.getY() - block.getY()) + other.face.getStepY() - face.getStepY();
        int dz = 2 * (other.z() - z()) + other.face.getStepZ() - face.getStepZ();
        return size > 1 && 4 * (dx * dx + dy * dy + dz * dz) <= (2 * size - 1) * (2 * size - 1);
    }

    public Set<SurfaceCell> brush(Level level, int radius) {
        Set<SurfaceCell> seen = new HashSet<>();
        var pending = new ArrayDeque<SurfaceCell>();
        pending.add(this);
        seen.add(this);
        for (int distance = 0; distance < radius; distance++) {
            int count = pending.size();
            for (int i = 0; i < count; i++) {
                for (SurfaceCell next : pending.remove().neighbors(level)) {
                    if (seen.add(next)) {
                        pending.add(next);
                    }
                }
            }
        }
        return seen;
    }
}

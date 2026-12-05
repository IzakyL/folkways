package io.github.izakyl.folkways.core.world.api;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class Reach {

    public static final double PLAYER_BLOCK_REACH = 4.5;

    public static final double EYE_HEIGHT = 1.62;

    public static final double IN_THE_CELL = 0.9D;

    public static final double CELL_HEIGHT = 1.0D;

    private static final int SPAN = Mth.ceil(PLAYER_BLOCK_REACH);

    private Reach() {
    }

    public static Optional<BlockPos> stanceHolding(Vec3 feet, Set<BlockPos> stances) {
        for (BlockPos stance : stances) {
            if (standingAt(feet, stance)) {
                return Optional.of(stance);
            }
        }
        return Optional.empty();
    }

    public static boolean standingAt(Vec3 feet, BlockPos stance) {
        double dx = feet.x - (stance.getX() + 0.5D);
        double dz = feet.z - (stance.getZ() + 0.5D);
        return dx * dx + dz * dz <= IN_THE_CELL * IN_THE_CELL
            && Math.abs(feet.y - stance.getY()) <= CELL_HEIGHT;
    }

    public static Set<BlockPos> footingsAround(ServerLevel level, BlockPos target, int span, int rise) {
        return footingsAround(level, target, span, rise, true);
    }

    private static Set<BlockPos> footingsAround(ServerLevel level, BlockPos target, int span, int rise,
            boolean keepouts) {
        if (!level.isLoaded(target)) {
            return Set.of();
        }
        Set<BlockPos> cells = new LinkedHashSet<>();
        for (int dx = -span; dx <= span; dx++) {
            for (int dy = -rise; dy <= rise; dy++) {
                for (int dz = -span; dz <= span; dz++) {
                    BlockPos feet = target.offset(dx, dy, dz);
                    if (level.isLoaded(feet) && Footing.geometryWithFeetAt(level, feet)
                            && (!keepouts || !Keepouts.forbidden(level, feet))) {
                        cells.add(feet.immutable());
                    }
                }
            }
        }
        return Set.copyOf(cells);
    }

    public static Set<BlockPos> workableCells(ServerLevel level, BlockPos target) {
        return workableCells(level, target, true);
    }

    /** Workable physical cells before the caller applies live keepouts. */
    public static Set<BlockPos> geometryCells(ServerLevel level, BlockPos target) {
        return workableCells(level, target, false);
    }

    private static Set<BlockPos> workableCells(ServerLevel level, BlockPos target, boolean keepouts) {
        Set<BlockPos> cells = new LinkedHashSet<>();
        if (!level.isLoaded(target)) {
            return Set.of();
        }
        for (BlockPos feet : reachableFeet(target)) {
            if (level.isLoaded(feet) && (keepouts ? Footing.withFeetAt(level, feet)
                    : Footing.geometryWithFeetAt(level, feet)) && inSight(level, feet, target)) {
                cells.add(feet);
            }
        }
        return Set.copyOf(cells);
    }

    private static Set<BlockPos> reachableFeet(BlockPos target) {
        Set<BlockPos> cells = new LinkedHashSet<>();
        for (BlockPos feet : BlockPos.betweenClosed(target.offset(-SPAN, -SPAN, -SPAN),
                target.offset(SPAN, SPAN, SPAN))) {
            if (withinReach(feet, target)) {
                cells.add(feet.immutable());
            }
        }
        return cells;
    }

    /** Footing and sight dependencies, including adjacent cells used by contextual shapes. */
    public static BlockWatch.Shape workableShape(BlockPos target) {
        Set<BlockPos> cells = new LinkedHashSet<>();
        for (BlockPos feet : reachableFeet(target)) {
            cells.add(feet.below());
            cells.add(feet);
            cells.add(feet.above());
            if (!touching(feet, target)) {
                BlockGetter.traverseBlocks(eyeAt(feet), Vec3.atCenterOf(target), cells, (visited, at) -> {
                    visited.add(at.immutable());
                    return null;
                }, visited -> null);
            }
        }
        return BlockWatch.Shape.around(cells, 1);
    }

    public static boolean withinReach(BlockPos feet, BlockPos target) {
        return Vec3.atBottomCenterOf(feet).distanceToSqr(Vec3.atCenterOf(target))
            <= PLAYER_BLOCK_REACH * PLAYER_BLOCK_REACH;
    }

    public static boolean inSight(ServerLevel level, BlockPos feet, BlockPos target) {
        if (touching(feet, target)) {
            return true;
        }
        BlockHitResult hit = level.clip(new ClipContext(eyeAt(feet), Vec3.atCenterOf(target),
            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(target);
    }

    private static Vec3 eyeAt(BlockPos feet) {
        return Vec3.atBottomCenterOf(feet).add(0, EYE_HEIGHT, 0);
    }

    private static boolean touching(BlockPos feet, BlockPos target) {
        return Math.abs(feet.getX() - target.getX()) <= 1
            && Math.abs(feet.getY() - target.getY()) <= 1
            && Math.abs(feet.getZ() - target.getZ()) <= 1;
    }
}

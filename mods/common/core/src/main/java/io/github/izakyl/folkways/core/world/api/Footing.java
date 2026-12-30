package io.github.izakyl.folkways.core.world.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class Footing {

    private static final double NEARLY_FULL = 14.0D / 16.0D;

    public static final TagKey<Block> NO_FOOTING = TagKey.create(Registries.BLOCK,
        PlatformIds.of("folkways_core", "no_footing"));

    @FunctionalInterface
    public interface Restriction {
        boolean forbids(ServerLevel level, BlockPos floor, BlockState state);
    }

    private static final List<Restriction> RESTRICTIONS = new CopyOnWriteArrayList<>();

    private Footing() {
    }

    /** For integrations whose support depends on more than a block tag. */
    public static void register(Restriction restriction) {
        RESTRICTIONS.add(restriction);
    }

    public static boolean withFeetAt(BlockGetter blocks, BlockPos feet) {
        BlockPos floor = feet.below();
        BlockState state = blocks.getBlockState(floor);
        return geometryWithFeetAt(blocks, feet, floor, state)
            && !forbidsStandingAbove(blocks, floor, state)
            && (!(blocks instanceof Level level) || !Keepouts.forbidden(level, feet));
    }

    /** Recheck live footing restrictions and spatial keepouts on a cached physical stance. */
    public static boolean allowedAt(ServerLevel level, BlockPos feet) {
        BlockPos floor = feet.below();
        return level.isLoaded(floor) && !forbidsStandingAbove(level, floor, level.getBlockState(floor))
            && !Keepouts.forbidden(level, feet);
    }

    /** Physical support and clearance only. Apply allowedAt when using cached results. */
    public static boolean geometryWithFeetAt(BlockGetter blocks, BlockPos feet) {
        BlockPos floor = feet.below();
        return geometryWithFeetAt(blocks, feet, floor, blocks.getBlockState(floor));
    }

    private static boolean geometryWithFeetAt(BlockGetter blocks, BlockPos feet, BlockPos floor, BlockState state) {
        return (holdsInPlace(blocks, feet) || supports(blocks, floor, state))
            && isPassable(blocks, feet) && isPassable(blocks, feet.above());
    }

    public static boolean holdsInPlace(BlockGetter blocks, BlockPos feet) {
        return ClimbableBlocks.isClimbable(blocks.getBlockState(feet));
    }

    public static boolean holdsAbove(BlockGetter blocks, BlockPos floor) {
        BlockState state = blocks.getBlockState(floor);
        return !forbidsStandingAbove(blocks, floor, state) && supports(blocks, floor, state);
    }

    private static boolean supports(BlockGetter blocks, BlockPos floor, BlockState state) {
        return state.isFaceSturdy(blocks, floor, Direction.UP)
            || ClimbableBlocks.offersFloor(state)
            || !state.getCollisionShape(blocks, floor).getFaceShape(Direction.UP).isEmpty()
            || nearlyFull(state.getCollisionShape(blocks, floor));
    }

    public static boolean forbidsStandingAbove(BlockState state) {
        return state.is(NO_FOOTING);
    }

    public static boolean forbidsStandingAbove(BlockGetter blocks, BlockPos floor, BlockState state) {
        if (forbidsStandingAbove(state)) {
            return true;
        }
        if (blocks instanceof ServerLevel level) {
            for (Restriction restriction : RESTRICTIONS) {
                if (restriction.forbids(level, floor, state)) {
                    return true;
                }
            }
        }
        return false;
    }

    // Farmland, a dirt path, soul sand or a chest tops out a little short of the block above: a face cut at the
    // top of the block finds nothing there, yet whoever stands on it has their feet in the cell above, as on a full
    // block. Without this, a cell of farmland with farmland all round has nowhere to stand to sow it.
    private static boolean nearlyFull(VoxelShape shape) {
        return nearlyFullHeight(shape) && shape.max(Direction.Axis.Y) <= 1.0D;
    }

    public static boolean nearlyFullHeight(VoxelShape shape) {
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) >= NEARLY_FULL;
    }

    public static boolean isPassable(BlockGetter blocks, BlockPos pos) {
        BlockState state = blocks.getBlockState(pos);
        return ClimbableBlocks.isClimbable(state) || state.getCollisionShape(blocks, pos).isEmpty();
    }
}

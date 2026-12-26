package io.github.izakyl.folkways.vanilla.person.ride;

import io.github.izakyl.folkways.core.work.support.walk.ResidentNodeEvaluator;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;

abstract class HorsePathTypes extends ResidentNodeEvaluator {
    HorsePathTypes() {
        super(null);
    }

    abstract boolean clear(BlockGetter level, Function<BlockPos, BlockState> blocks, double x, double y, double z);

    boolean clear(double x, double y, double z) {
        return clear(currentContext.level(), currentContext::getBlockState, x, y, z);
    }

    @Override
    public PathType getPathType(PathfindingContext context, int x, int y, int z) {
        PathType type = super.getPathType(context, x, y, z);
        return clear(context.level(), context::getBlockState, x + .5, y, z + .5) ? type : PathType.BLOCKED;
    }
}

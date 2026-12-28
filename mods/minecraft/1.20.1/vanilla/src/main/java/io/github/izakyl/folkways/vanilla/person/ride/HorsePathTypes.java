package io.github.izakyl.folkways.vanilla.person.ride;

import io.github.izakyl.folkways.core.work.support.walk.ResidentNodeEvaluator;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;

abstract class HorsePathTypes extends ResidentNodeEvaluator {
    HorsePathTypes() {
        super(null);
    }

    abstract boolean clear(BlockGetter level, Function<BlockPos, BlockState> blocks, double x, double y, double z);

    boolean clear(double x, double y, double z) {
        return clear(level, level::getBlockState, x, y, z);
    }

    @Override
    public BlockPathTypes getBlockPathType(BlockGetter context, int x, int y, int z) {
        BlockPathTypes type = super.getBlockPathType(context, x, y, z);
        return clear(context, context::getBlockState, x + .5, y, z + .5) ? type : BlockPathTypes.BLOCKED;
    }
}

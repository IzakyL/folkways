package io.github.izakyl.folkways.core.work.support.walk;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.Node;

public class ResidentNodeEvaluator extends ResidentWalkNodes<BlockGetter, BlockPathTypes> {
    private static final Types<BlockPathTypes> TYPES = new Types<>(
        BlockPathTypes.BLOCKED, BlockPathTypes.DAMAGE_FIRE, BlockPathTypes.FENCE, BlockPathTypes.DOOR_WOOD_CLOSED,
        BlockPathTypes.TRAPDOOR, BlockPathTypes.OPEN, BlockPathTypes.WALKABLE, BlockPathTypes.DANGER_OTHER);

    public ResidentNodeEvaluator(@Nullable BlockPos start) {
        super(start, TYPES);
    }

    @Override
    BlockGetter context() {
        return level;
    }

    @Override
    BlockGetter blocks(BlockGetter context) {
        return context;
    }

    @Override
    BlockState state(BlockGetter context, BlockPos pos) {
        return context.getBlockState(pos);
    }

    @Override
    public BlockPathTypes getBlockPathType(BlockGetter context, int x, int y, int z) {
        if (blocked(context, x, y, z)) {
            return BlockPathTypes.BLOCKED;
        }
        return adjust(context, super.getBlockPathType(context, x, y, z), x, y, z);
    }

    @Override
    @Nullable
    Node climbNode(int x, int y, int z) {
        BlockPathTypes type = getCachedBlockType(mob, x, y, z);
        if (type != BlockPathTypes.WALKABLE || mob.getPathfindingMalus(type) < 0.0F) {
            return null;
        }
        Node node = getNode(x, y, z);
        node.type = type;
        node.costMalus = Math.max(node.costMalus, mob.getPathfindingMalus(type));
        return node;
    }
}

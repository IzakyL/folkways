package io.github.izakyl.folkways.core.work.support.walk;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;

public class ResidentNodeEvaluator extends ResidentWalkNodes<PathfindingContext, PathType> {
    private static final Types<PathType> TYPES = new Types<>(
        PathType.BLOCKED, PathType.DAMAGE_FIRE, PathType.FENCE, PathType.DOOR_WOOD_CLOSED,
        PathType.TRAPDOOR, PathType.OPEN, PathType.WALKABLE, PathType.DANGER_OTHER);

    public ResidentNodeEvaluator(@Nullable BlockPos start) {
        super(start, TYPES);
    }

    @Override
    PathfindingContext context() {
        return currentContext;
    }

    @Override
    BlockGetter blocks(PathfindingContext context) {
        return context.level();
    }

    @Override
    BlockState state(PathfindingContext context, BlockPos pos) {
        return context.getBlockState(pos);
    }

    @Override
    public PathType getPathType(PathfindingContext context, int x, int y, int z) {
        if (blocked(context, x, y, z)) {
            return PathType.BLOCKED;
        }
        return adjust(context, super.getPathType(context, x, y, z), x, y, z);
    }

    @Override
    @Nullable
    Node climbNode(int x, int y, int z) {
        PathType type = getCachedPathType(x, y, z);
        if (type != PathType.WALKABLE || mob.getPathfindingMalus(type) < 0.0F) {
            return null;
        }
        Node node = getNode(x, y, z);
        node.type = type;
        node.costMalus = Math.max(node.costMalus, mob.getPathfindingMalus(type));
        return node;
    }
}

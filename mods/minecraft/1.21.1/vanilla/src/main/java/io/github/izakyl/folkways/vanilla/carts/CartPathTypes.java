package io.github.izakyl.folkways.vanilla.carts;

import io.github.izakyl.folkways.core.shell.carts.CartClearance;
import io.github.izakyl.folkways.core.work.support.walk.ResidentNodeEvaluator;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;

abstract class CartPathTypes extends ResidentNodeEvaluator {
    CartPathTypes(@Nullable BlockPos start) {
        super(start);
    }

    @Override
    public PathType getPathType(PathfindingContext context, int x, int y, int z) {
        PathType type = super.getPathType(context, x, y, z);
        return clear(context, x + 0.5D, y, z + 0.5D) ? type : PathType.BLOCKED;
    }

    protected abstract double radius();

    protected boolean clear(double x, double y, double z) {
        return clear(currentContext, x, y, z);
    }

    private boolean clear(PathfindingContext context, double x, double y, double z) {
        return CartClearance.clear(context.level(), x, y, z, radius(), mob.getBbHeight(),
            at -> switch (super.getPathType(context, at.getX(), at.getY(), at.getZ())) {
                case BLOCKED, DAMAGE_FIRE, DAMAGE_OTHER, LAVA, WATER -> false;
                default -> true;
            });
    }
}

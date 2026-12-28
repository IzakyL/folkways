package io.github.izakyl.folkways.vanilla.carts;

import io.github.izakyl.folkways.core.shell.carts.CartClearance;
import io.github.izakyl.folkways.core.work.support.walk.ResidentNodeEvaluator;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.pathfinder.BlockPathTypes;

abstract class CartPathTypes extends ResidentNodeEvaluator {
    CartPathTypes(@Nullable BlockPos start) {
        super(start);
    }

    @Override
    public BlockPathTypes getBlockPathType(BlockGetter context, int x, int y, int z) {
        BlockPathTypes type = super.getBlockPathType(context, x, y, z);
        return clear(context, x + 0.5D, y, z + 0.5D) ? type : BlockPathTypes.BLOCKED;
    }

    protected abstract double radius();

    protected boolean clear(double x, double y, double z) {
        return clear(level, x, y, z);
    }

    private boolean clear(BlockGetter context, double x, double y, double z) {
        return CartClearance.clear(context, x, y, z, radius(), mob.getBbHeight(),
            at -> switch (super.getBlockPathType(context, at.getX(), at.getY(), at.getZ())) {
                case BLOCKED, DAMAGE_FIRE, DAMAGE_OTHER, LAVA, WATER -> false;
                default -> true;
            });
    }
}

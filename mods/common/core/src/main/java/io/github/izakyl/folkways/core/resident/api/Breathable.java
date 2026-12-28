package io.github.izakyl.folkways.core.resident.api;

import io.github.izakyl.folkways.core.base.GameRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;

public final class Breathable {

    private Breathable() {
    }

    /** A place to remain must let the body breathe, using the same fluid and effect rules as living entities. */
    public static boolean canStay(Mob body, BlockPos feet) {
        return canStay(body, body.level(), feet);
    }

    public static boolean canStay(Mob body, BlockGetter blocks, BlockPos feet) {
        BlockPos eyes = BlockPos.containing(feet.getX() + 0.5D,
            feet.getY() + body.getEyeHeight(), feet.getZ() + 0.5D);
        var fluid = blocks.getFluidState(eyes);
        return fluid.isEmpty() || blocks.getBlockState(eyes).is(Blocks.BUBBLE_COLUMN)
            || MobEffectUtil.hasWaterBreathing(body) || !GameRuntime.canDrown(body, fluid);
    }

}

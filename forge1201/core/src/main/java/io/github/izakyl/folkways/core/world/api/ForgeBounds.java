package io.github.izakyl.folkways.core.world.api;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

public final class ForgeBounds {
    private ForgeBounds() {
    }

    public static AABB blocks(BlockPos first, BlockPos second) {
        return new AABB(first).minmax(new AABB(second));
    }

    public static BlockPos min(BlockPos a, BlockPos b) {
        return new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
    }

    public static BlockPos max(BlockPos a, BlockPos b) {
        return new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
    }
}

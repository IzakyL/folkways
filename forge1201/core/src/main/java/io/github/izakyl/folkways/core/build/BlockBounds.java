package io.github.izakyl.folkways.core.build;

import net.minecraft.core.BlockPos;

public final class BlockBounds {

    private BlockBounds() {
    }

    public static BlockPos min(BlockPos left, BlockPos right) {
        return new BlockPos(Math.min(left.getX(), right.getX()), Math.min(left.getY(), right.getY()),
            Math.min(left.getZ(), right.getZ()));
    }

    public static BlockPos max(BlockPos left, BlockPos right) {
        return new BlockPos(Math.max(left.getX(), right.getX()), Math.max(left.getY(), right.getY()),
            Math.max(left.getZ(), right.getZ()));
    }
}

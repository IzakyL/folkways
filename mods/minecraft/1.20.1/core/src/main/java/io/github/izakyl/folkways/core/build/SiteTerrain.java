package io.github.izakyl.folkways.core.build;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;

public final class SiteTerrain {
    private SiteTerrain() { }

    static BlockPathTypes pathType(ServerLevel level, Mob body, BlockPos feet) {
        return WalkNodeEvaluator.getBlockPathTypeStatic(level, feet.mutable());
    }

    public static ClipContext surfaceRay(Vec3 from, Vec3 to, @Nullable Entity looker) {
        return new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, looker);
    }
}

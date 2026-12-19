package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.resident.api.Body;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

public final class FormationTerrain {
    private FormationTerrain() {
    }

    public static boolean walkable(Body body, BlockPos feet) {
        return WalkNodeEvaluator.getPathTypeStatic(new PathfindingContext(body.mob().level(), body.mob()), feet.mutable())
            == PathType.WALKABLE;
    }
}

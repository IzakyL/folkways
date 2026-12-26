package io.github.izakyl.folkways.core.combat.api;

import io.github.izakyl.folkways.core.resident.api.Body;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

public final class FormationTerrain {
    private FormationTerrain() {
    }

    public static boolean walkable(Body body, BlockPos feet) {
        return WalkNodeEvaluator.getBlockPathTypeStatic(body.mob().level(), feet.mutable())
            == BlockPathTypes.WALKABLE;
    }
}

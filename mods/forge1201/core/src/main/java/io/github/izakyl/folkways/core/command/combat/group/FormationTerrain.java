package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.resident.api.Body;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

final class FormationTerrain {
    private FormationTerrain() {
    }

    static boolean walkable(Body body, BlockPos feet) {
        return WalkNodeEvaluator.getBlockPathTypeStatic(body.mob().level(), feet.mutable())
            == BlockPathTypes.WALKABLE;
    }
}

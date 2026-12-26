package io.github.izakyl.folkways.core.world.internal;

import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.NodeEvaluator;

@FunctionalInterface
interface Walkable {
    boolean test(int x, int y, int z);

    static Walkable of(NodeEvaluator evaluator, PathNavigationRegion region, Walker walker) {
        return (x, y, z) -> {
            var type = evaluator.getBlockPathType(region, x, y, z, walker.body());
            return type != BlockPathTypes.OPEN && walker.body().getPathfindingMalus(type) >= 0.0F;
        };
    }
}

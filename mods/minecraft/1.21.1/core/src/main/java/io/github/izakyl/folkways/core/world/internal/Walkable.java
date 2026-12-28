package io.github.izakyl.folkways.core.world.internal;

import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;

@FunctionalInterface
interface Walkable {
    boolean test(int x, int y, int z);

    static Walkable of(NodeEvaluator evaluator, PathNavigationRegion region, Walker walker) {
        PathfindingContext context = new PathfindingContext(region, walker.body());
        return (x, y, z) -> {
            var type = evaluator.getPathTypeOfMob(context, x, y, z, walker.body());
            return type != PathType.OPEN && walker.body().getPathfindingMalus(type) >= 0.0F;
        };
    }
}

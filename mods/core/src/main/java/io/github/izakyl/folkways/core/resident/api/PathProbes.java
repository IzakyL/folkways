package io.github.izakyl.folkways.core.resident.api;

import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;

/** Independent navigation probes that never change the body's active route. */
public final class PathProbes {

    private static BiFunction<Mob, Level, PathNavigation> factory = GroundPathNavigation::new;

    private PathProbes() {
    }

    public static void install(BiFunction<Mob, Level, PathNavigation> installed) {
        factory = installed;
    }

    public static Path to(Mob body, Level level, BlockPos target) {
        return factory.apply(body, level).createPath(target, 0);
    }
}

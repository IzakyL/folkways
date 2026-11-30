package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.build.district.SurfaceAtlas;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.front.api.Settings;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.Direction;

public record Commission(Hint hint, Settings settings, World world, Direction facing, long seed, Direction normal, Set<SurfaceCell> anchors) {

    public Commission {
        Objects.requireNonNull(hint, "hint");
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(world, "world");
        anchors = Set.copyOf(anchors);
        Objects.requireNonNull(normal, "normal");
        if (facing == null || facing.getAxis() == Direction.Axis.Y) {
            facing = Direction.NORTH;
        }
    }

    public Commission(Hint hint, Settings settings, World world, Direction facing, long seed) {
        this(hint, settings, world, facing, seed, Direction.UP, Set.of());
    }

    public String mount() {
        return SurfaceAtlas.mount(normal);
    }

    public Commission(Hint hint, Settings settings, long seed) {
        this(hint, settings, World.NONE, Direction.NORTH, seed);
    }
}

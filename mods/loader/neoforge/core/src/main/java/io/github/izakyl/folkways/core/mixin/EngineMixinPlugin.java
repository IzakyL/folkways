package io.github.izakyl.folkways.core.mixin;

import io.github.izakyl.folkways.core.base.FolkwaysMixinPlugin;
import java.util.List;
import java.util.Set;

public final class EngineMixinPlugin extends FolkwaysMixinPlugin {

    @Override
    protected Set<String> createOnly() {
        return Set.of();
    }

    @Override
    protected List<Degradable> degradable() {
        return List.of(
            Degradable.common("LevelMixin", "net.minecraft.world.level.Level",
                "a write into a colony's member block no longer reaches the colony, so goods put into a "
                    + "chest are seen only once something else changes that colony, and a block change no "
                    + "longer dirties the reachability graph, so it is rebuilt only when a body wanders "
                    + "off it or a passage moves"),
            Degradable.common("PathNavigationMixin",
                "net.minecraft.world.entity.ai.navigation.PathNavigation",
                "resident pathfinding sees only the blocks of the world itself, so a body walks "
                    + "through a standing carriage as if it were not there and never onto one"));
    }
}

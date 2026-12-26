package io.github.izakyl.folkways.core.shell.epicfight;

import io.github.izakyl.folkways.core.base.FolkwaysMixinPlugin;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import java.util.List;
import java.util.Set;

public final class EpicFightMixinPlugin extends FolkwaysMixinPlugin {
    @Override
    protected Set<String> createOnly() {
        return Set.of();
    }

    @Override
    protected List<Degradable> degradable() {
        return List.of();
    }

    @Override
    protected boolean enabled(String mixin) {
        return OptionalIntegrations.EPIC_FIGHT.enabled();
    }
}

package io.github.izakyl.folkways.core.shell.toms;

import io.github.izakyl.folkways.core.base.FolkwaysMixinPlugin;
import io.github.izakyl.folkways.core.base.ModBootstrap;
import java.util.List;
import java.util.Set;

public final class TomsMixinPlugin extends FolkwaysMixinPlugin {
    @Override
    protected boolean enabled(String mixin) {
        return ModBootstrap.present("toms_storage");
    }

    @Override
    protected Set<String> createOnly() {
        return Set.of();
    }

    @Override
    protected List<Degradable> degradable() {
        return List.of();
    }
}

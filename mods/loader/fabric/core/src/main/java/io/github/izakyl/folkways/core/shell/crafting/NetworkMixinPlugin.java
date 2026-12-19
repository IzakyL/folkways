package io.github.izakyl.folkways.core.shell.crafting;

import io.github.izakyl.folkways.core.base.FolkwaysMixinPlugin;
import io.github.izakyl.folkways.core.base.ModBootstrap;
import java.util.List;
import java.util.Set;

public final class NetworkMixinPlugin extends FolkwaysMixinPlugin {
    @Override
    protected boolean enabled(String mixin) {
        return mixin.startsWith("Ae2") && ModBootstrap.present("ae2")
            || mixin.startsWith("Rs2") && ModBootstrap.present("refinedstorage");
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

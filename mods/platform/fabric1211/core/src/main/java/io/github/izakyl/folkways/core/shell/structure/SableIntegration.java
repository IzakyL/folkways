package io.github.izakyl.folkways.core.shell.structure;

import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.world.api.FrameCopies;
import io.github.izakyl.folkways.core.world.api.Structures;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import net.fabricmc.api.ModInitializer;

public final class SableIntegration implements ModInitializer {
    @Override
    public void onInitialize() {
        if (GameRuntime.isLoaded("sable")) {
            WorldSpaces.install(new SableSpaces());
            FrameCopies.install(new SableCopies());
            Structures.install(SableObstacles.class, new SableObstacles());
            PlatformModEvent.listen(Declaring.class, event -> event.passage(new SablePassage()));
        }
    }
}

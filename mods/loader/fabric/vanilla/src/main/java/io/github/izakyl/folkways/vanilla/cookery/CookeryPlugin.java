package io.github.izakyl.folkways.vanilla.cookery;

import io.github.izakyl.folkways.core.base.ModBootstrap;
import io.github.izakyl.folkways.core.base.PlatformEvent;
import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import java.util.function.BiConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

public final class CookeryPlugin {
    private CookeryPlugin() {
    }

    public static void onJoin(BiConsumer<Entity, Level> listener) {
        WorldEvents.onJoin((level, entity) -> listener.accept(entity, level));
    }

    public static void install() {
        if (!OptionalIntegrations.COOKERY.enabled()) {
            return;
        }
        PlatformModEvent.listen(Declaring.class, CookeryContent::declare);
        PlatformModEvent.listen(Relating.class, CookeryContent::relate);
        PlatformModEvent.listen(Registering.class, CookeryContent::enroll);
        PlatformEvent.listen(DefinedFacilities.CoverageChanged.class, CookeryContent::coverageChanged);
        if (ModBootstrap.client()) {
            CookeryScenes.declare();
        }
    }
}

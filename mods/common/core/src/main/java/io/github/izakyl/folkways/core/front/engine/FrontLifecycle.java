package io.github.izakyl.folkways.core.front.engine;

import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyLifecycle;
import io.github.izakyl.folkways.core.colony.api.KitRules;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.ui.FilterStacks;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyScopes;
import io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities;
import io.github.izakyl.folkways.core.front.engine.colony.LaborDebug;
import io.github.izakyl.folkways.core.front.engine.colony.PanelFacilities;
import io.github.izakyl.folkways.core.front.engine.item.BookLookup;
import io.github.izakyl.folkways.core.front.engine.item.FilterStackCodec;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;

public final class FrontLifecycle {

    private FrontLifecycle() {
    }

    public static void install() {
        Fronts.install(ColonyFront::of);
        BookLookup.install();
        KitRules.install(colony -> ColonyFront.of(colony).toolRules());
        ColonyLifecycle.listen(new ColonyLifecycle.Listener() {
            @Override
            public Runnable relocating(MinecraftServer server, Colony colony, Map<WorldPos, WorldPos> moved) {
                return () -> ColonyFront.forget(colony.id());
            }

            @Override
            public void closed(Colony colony, Closing why) {
                ColonyFront.forget(colony.id());
            }
        });
        HeldFacilities.install();
        ColonyScopes.install();
        PanelFacilities.install();
        Pages.install(Books::acting);
        FilterStacks.install(new FilterStackCodec());
        LaborDebug.install();
    }

    public static void declare(Declaring event) {
        event.colony(Fronts.OWNER, scope -> {
            ColonyFront.refresh(scope.colony());
            var held = new LinkedHashMap<HeldFacilities.Held, Runnable>();
            scope.tick(server -> HeldFacilities.refresh(scope.colony(), server, held));
            scope.closed(why -> held.values().forEach(Runnable::run));
            scope.closed(why -> ColonyFront.forget(scope.colony().id()));
        });
    }
}

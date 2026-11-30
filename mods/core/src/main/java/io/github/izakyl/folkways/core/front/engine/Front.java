package io.github.izakyl.folkways.core.front.engine;

import io.github.izakyl.folkways.core.colony.api.KitRules;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.ui.FilterStacks;
import io.github.izakyl.folkways.core.front.api.ui.Pages;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.front.engine.authority.ColonyAuthority;
import io.github.izakyl.folkways.core.colony.charter.FtbTeams;
import io.github.izakyl.folkways.core.colony.charter.Teams;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.LaborDebug;
import io.github.izakyl.folkways.core.front.engine.item.BookLookup;
import io.github.izakyl.folkways.core.front.engine.item.FilterStackCodec;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysDataComponents;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysItems;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysPlayerAttachments;
import io.github.izakyl.folkways.core.front.ui.screen.ColonyShell;
import io.github.izakyl.folkways.core.front.ui.screen.PageKinds;
import java.util.Optional;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

public final class Front {

    private Front() {
    }

    public static void install(IEventBus modBus) {
        Fronts.install(ColonyFront::of);
        KitRules.install(colony -> ColonyFront.of(colony).toolRules());
        NeoForge.EVENT_BUS.addListener(
            (TagsUpdatedEvent event) -> ColonyFront.toolsReloaded());
        Pages.install(player -> ColonyAuthority.of(player, Optional.empty()).map(ColonyAuthority::colony));
        FilterStacks.install(new FilterStackCodec());
        FrontLifecycle.install();
        io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities.install();
        io.github.izakyl.folkways.core.front.engine.colony.ColonyScopes.install();
        io.github.izakyl.folkways.core.front.engine.colony.PanelFacilities.install();
        modBus.addListener(Declaring.class, event ->
            event.colony(Fronts.OWNER, scope -> {
                ColonyFront.refresh(scope.colony());
                var held = new java.util.LinkedHashMap<io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities.Held, Runnable>();
                scope.tick(server -> io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities.refresh(
                    scope.colony(), server, held));
                scope.closed(why -> held.values().forEach(Runnable::run));
                scope.closed(why -> ColonyFront.forget(scope.colony().id()));
            }));
        LaborDebug.install();
        BookLookup.install();
        if (ModList.get().isLoaded(FtbTeams.MOD_ID)) {
            Teams.install(new FtbTeams());
        }
        FolkwaysDataComponents.register(modBus);
        FolkwaysItems.register(modBus);
        FolkwaysPlayerAttachments.register(modBus);
        ColonyShell.register();
        modBus.addListener(RegisteringUi.class, PageKinds::registerUi);
        modBus.addListener(BuildCreativeModeTabContentsEvent.class, event -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                event.accept(FolkwaysItems.COLONY_BOOK.get());
            }
        });
    }
}

package io.github.izakyl.folkways.core.front.engine;

import io.github.izakyl.folkways.core.colony.charter.FtbTeams;
import io.github.izakyl.folkways.core.colony.charter.Teams;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.operation.SettingsDraft;
import io.github.izakyl.folkways.core.front.engine.registry.NeoForgeDataComponents;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysItems;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysPlayerAttachments;
import io.github.izakyl.folkways.core.front.ui.screen.PageKinds;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class Front {

    private Front() {
    }

    public static void install(IEventBus modBus) {
        FrontLifecycle.install();
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> PanelSession.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                PanelSession.forget(player);
                SettingsDraft.left(player);
            }
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            PanelSession.stop(event.getServer());
            SettingsDraft.stopped();
        });
        NeoForge.EVENT_BUS.addListener(
            (TagsUpdatedEvent event) -> ColonyFront.toolsReloaded());
        modBus.addListener(Declaring.class, FrontLifecycle::declare);
        if (ModList.get().isLoaded(FtbTeams.MOD_ID)) {
            Teams.install(new FtbTeams());
        }
        NeoForgeDataComponents.register(modBus);
        FolkwaysItems.register(modBus);
        FolkwaysPlayerAttachments.register(modBus);
        modBus.addListener(RegisteringUi.class, PageKinds::registerUi);
        modBus.addListener(BuildCreativeModeTabContentsEvent.class, event -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                event.accept(FolkwaysItems.COLONY_BOOK.get());
            }
        });
    }
}

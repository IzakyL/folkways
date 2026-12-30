package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.store.StoreContent;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.base.PlatformEvent;
import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.build.BuildPlugin;
import io.github.izakyl.folkways.core.card.net.CardSyncEvents;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.charter.PlayerChoice;
import io.github.izakyl.folkways.core.colony.charter.FtbTeams;
import io.github.izakyl.folkways.core.colony.charter.Invitations;
import io.github.izakyl.folkways.core.colony.charter.Teams;
import io.github.izakyl.folkways.core.colony.internal.ColonyMembership;
import io.github.izakyl.folkways.core.colony.internal.ColonyRegistry;
import io.github.izakyl.folkways.core.combat.api.ColonyDamageEvents;
import io.github.izakyl.folkways.core.combat.api.StdBallistics;
import io.github.izakyl.folkways.core.command.RtsIntegration;
import io.github.izakyl.folkways.core.equipment.internal.EquipmentIntegration;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.internal.FacilitySetup;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.front.engine.FrontLifecycle;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.item.FabricBook;
import io.github.izakyl.folkways.core.front.engine.operation.SettingsDraft;
import io.github.izakyl.folkways.core.front.ui.screen.PageKinds;
import io.github.izakyl.folkways.core.inventory.internal.PortHooks;
import io.github.izakyl.folkways.core.library.LibraryCommand;
import io.github.izakyl.folkways.core.resident.internal.FolkwaysAttachments;
import io.github.izakyl.folkways.core.runtime.DebugHistory;
import io.github.izakyl.folkways.core.runtime.InventoryEvents;
import io.github.izakyl.folkways.core.runtime.Labor;
import io.github.izakyl.folkways.core.runtime.RecentErrors;
import io.github.izakyl.folkways.core.shell.carts.upgrade.CartsUpgrades;
import io.github.izakyl.folkways.core.shell.chiselsandbits.upgrade.CarvingUpgrades;
import io.github.izakyl.folkways.core.shell.cookery.upgrade.CookeryUpgrades;
import io.github.izakyl.folkways.core.shell.create.upgrade.CreateUpgrades;
import io.github.izakyl.folkways.core.shell.golems.upgrade.GolemsUpgrades;
import io.github.izakyl.folkways.core.shell.storage.FabricStorage;
import io.github.izakyl.folkways.core.shell.warfare.upgrade.FirearmsUpgrades;
import io.github.izakyl.folkways.core.upgrade.CoreUpgrades;
import io.github.izakyl.folkways.core.work.internal.LaborIncident;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;

public final class FolkwaysCoreMod implements ModInitializer {
    public static final String MOD_ID = "folkways_core";
    public static final String CORE_ID = MOD_ID;
    public static final String NETWORK_VERSION = FabricLoader.getInstance().getModContainer(CORE_ID)
        .orElseThrow().getMetadata().getVersion().getFriendlyString();

    private final Labor labor = new Labor();

    // Both environment entrypoints run after all mods have registered their items.
    // The shared declaration ledger reads those items and must open exactly once.
    public static void openDeclarations() {
        CoreBootstrap.openDeclarations();
    }

    @Override
    public void onInitialize() {
        GameRuntime.install();
        FabricBook.register();
        CoreBootstrap.registerState();
        CoreUpgrades.register();
        io.github.izakyl.folkways.core.state.internal.FacilityStateEntries.install();
        BuildPlugin.install();
        PlayChannel.listen(CoreBootstrap::registerPackets);
        CardSyncEvents.install();
        CoreBootstrap.installTopics();
        CookeryUpgrades.register();
        CartsUpgrades.register();
        FirearmsUpgrades.register();
        CreateUpgrades.register();
        GolemsUpgrades.register();
        CarvingUpgrades.register();
        PortHooks.install();
        FabricStorage.install();
        CoreBootstrap.installWork();
        CoreBootstrap.installWorld();
        CoreBootstrap.installCombat();
        ColonyDamageEvents.install();
        FolkwaysAttachments.register();
        ColonyMembership.install();
        FrontLifecycle.install();
        PlatformModEvent.listen(Declaring.class, FrontLifecycle::declare);
        PlatformModEvent.listen(RegisteringUi.class, PageKinds::registerUi);
        CoreBootstrap.installFacilities();
        PlatformModEvent.listen(Declaring.class, FacilitySetup::declare);
        RtsIntegration.install();
        EquipmentIntegration.install();
        InventoryEvents.install();
        StdBallistics.install();
        PlatformModEvent.listen(Declaring.class, CoreBootstrap::declare);
        PlatformModEvent.listen(Registering.class, StoreContent::enroll);
        PlatformModEvent.listen(RegisteringUi.class, StoreContent::outline);

        // Fabric has no separate common setup phase. Complete all extension registrations
        // before opening the shared declaration and enrollment ledgers.
        for (var extension : FabricLoader.getInstance().getEntrypoints("folkways", ModInitializer.class)) {
            extension.onInitialize();
        }
        if (GameRuntime.isLoaded(FtbTeams.MOD_ID)) {
            Teams.install(new FtbTeams());
        }

        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
            LibraryCommand.registerCommands(dispatcher);
            Invitations.registerCommands(dispatcher);
        });
        ServerPlayConnectionEvents.JOIN.register((connection, sender, server) ->
            ColonyRegistry.get(server).rejectPlayer(connection.player));
        PlayerChoice.install(FolkwaysAttachments::persistent);
        PlatformEvent.listen(LaborIncident.class, DebugHistory::incident);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> CoreBootstrap.start(server, labor));
        ServerTickEvents.END_SERVER_TICK.register(labor::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(Charters::tick);
        ServerTickEvents.END_SERVER_TICK.register(PanelSession::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((connection, server) -> {
            PanelSession.forget(connection.player);
            SettingsDraft.left(connection.player);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(PanelSession::stop);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SettingsDraft.stopped());
        ServerWorldEvents.UNLOAD.register((server, level) -> HousingRooms.unload(level));
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
            CoreBootstrap.forgetTags();
            ColonyFront.toolsReloaded();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> CoreBootstrap.forgetServer(server, labor));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            CoreBootstrap.forgetServer(server, labor);
            RecentErrors.uninstall();
        });
    }
}

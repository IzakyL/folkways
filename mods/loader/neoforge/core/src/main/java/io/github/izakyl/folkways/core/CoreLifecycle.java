package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.store.StoreContent;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.base.FolkwaysMixinPlugin;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.base.persist.upgrade.ConfigRenames;
import io.github.izakyl.folkways.core.build.BuildPlugin;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.charter.Invitations;
import io.github.izakyl.folkways.core.colony.internal.ColonyRegistry;
import io.github.izakyl.folkways.core.combat.api.StdBallistics;
import io.github.izakyl.folkways.core.command.RtsIntegration;
import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.equipment.internal.EquipmentIntegration;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.internal.FacilitySetup;
import io.github.izakyl.folkways.core.front.engine.Front;
import io.github.izakyl.folkways.core.inventory.internal.PortHooks;
import io.github.izakyl.folkways.core.library.LibraryCommand;
import io.github.izakyl.folkways.core.library.LoosePack;
import io.github.izakyl.folkways.core.resident.internal.FolkwaysAttachments;
import io.github.izakyl.folkways.core.runtime.DebugHistory;
import io.github.izakyl.folkways.core.runtime.Labor;
import io.github.izakyl.folkways.core.runtime.RecentErrors;
import io.github.izakyl.folkways.core.shell.ae2.Ae2Integration;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.shell.chiselsandbits.CandBIntegration;
import io.github.izakyl.folkways.core.shell.colossalchests.ChestsIntegration;
import io.github.izakyl.folkways.core.shell.crafting.NetworkPanel;
import io.github.izakyl.folkways.core.shell.golems.GolemPlugin;
import io.github.izakyl.folkways.core.shell.rs2.Rs2Bindings;
import io.github.izakyl.folkways.core.shell.storage.drawers.DrawersIntegration;
import io.github.izakyl.folkways.core.shell.storage.functional.FunctionalIntegration;
import io.github.izakyl.folkways.core.shell.storage.sophisticated.BackpacksIntegration;
import io.github.izakyl.folkways.core.shell.toms.TomsIntegration;
import io.github.izakyl.folkways.core.world.api.FieldSpawnEvents;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** The engine and built-in listeners run in the same order on all NeoForge versions. */
public abstract class CoreLifecycle {
    // Core owns the engine content namespace. Extensions use their own mod ids.
    public static final String MOD_ID = "folkways_core";

    // The mod this class is: the engine, which the other Folkways mods install their plugins over.
    public static final String CORE_ID = "folkways_core";

    // Every Folkways mod ships in one release, and client and server run the same build, so the release
    // version is the protocol version of every Folkways payload.
    public static final String NETWORK_VERSION = ModList.get().getModContainerById(CORE_ID)
        .orElseThrow().getModInfo().getVersion().toString();

    private final Labor labor = new Labor();

    protected final void registerState(IEventBus modBus) {
        io.github.izakyl.folkways.core.state.internal.FacilityStateEntries.install();
        BuildPlugin.install(modBus);
        PlayChannel.listen(modBus, CoreBootstrap::registerPackets);
        CoreBootstrap.installTopics();
        ConfigRenames.registerMerge("folkways_vanilla-server.toml", "folkways_core-server.toml",
            java.util.List.of("blueprints.simpleConstruction", "blueprints.maxBuildCells",
                "blueprints.maxBlueprintVolume", "blueprints.drawSeconds", "perks.buildingHaste"));
    }

    protected final void installWork(ModContainer container) {
        PortHooks.install();
        container.registerConfig(ModConfig.Type.SERVER, FolkwaysConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, FolkwaysClientConfig.SPEC);
        CoreBootstrap.installWork();
    }

    protected final void listen(IEventBus modBus) {
        FolkwaysAttachments.register(modBus);
        Front.install(modBus);
        RtsIntegration.install(modBus);
        EquipmentIntegration.install(modBus);
        CoreBootstrap.installFacilities();
        CoreBootstrap.installCombat();
        modBus.addListener(FacilitySetup::declare);
        StdBallistics.install();
        modBus.addListener(Declaring.class, CoreBootstrap::declare);
        modBus.addListener(Registering.class, StoreContent::enroll);
        modBus.addListener(RegisteringUi.class, StoreContent::outline);
        modBus.addListener(FMLCommonSetupEvent.class, CoreLifecycle::openDeclarations);
        modBus.addListener(CoreLifecycle::reportDegradedMixins);
        modBus.addListener(LoosePack::addPackFinder);
        modBus.addListener(ModConfigEvent.Loading.class, event -> PerkPool.regrant());
        modBus.addListener(ModConfigEvent.Reloading.class, event -> PerkPool.regrant());
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> LibraryCommand.registerCommands(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener(this::onServerStarting);
        NeoForge.EVENT_BUS.addListener(PlayerLoggedInEvent.class,
            event -> {
                if (event.getEntity() instanceof ServerPlayer player) {
                    ColonyRegistry.get(player.level().getServer()).rejectPlayer(player);
                }
            });
        NeoForge.EVENT_BUS.addListener(DebugHistory::incident);
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event ->
            Invitations.registerCommands(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> labor.onServerTick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(FieldSpawnEvents::positionCheck);
        NeoForge.EVENT_BUS.addListener(FieldSpawnEvents::unload);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload event) ->
            HousingRooms.unload(event.getLevel()));
        NeoForge.EVENT_BUS.addListener(FieldSpawnEvents::unloadChunk);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> Charters.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.TagsUpdatedEvent.class, event -> {
            CoreBootstrap.forgetTags();
        });
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);
        NeoForge.EVENT_BUS.addListener(this::onServerStopped);
    }

    private static void openDeclarations(FMLCommonSetupEvent event) {
        event.enqueueWork(CoreBootstrap::openDeclarations);
    }

    private void onServerStarting(ServerStartingEvent event) {
        CoreBootstrap.start(event.getServer(), labor);
    }

    private void onServerStopping(ServerStoppingEvent event) {
        CoreBootstrap.forgetServer(event.getServer(), labor);
    }

    private void onServerStopped(ServerStoppedEvent event) {
        CoreBootstrap.forgetServer(event.getServer(), labor);
        RecentErrors.uninstall();
    }

    private static void reportDegradedMixins(FMLCommonSetupEvent event) {
        FolkwaysMixinPlugin.logDegradations();
    }

    protected static void installGolems(IEventBus modBus) {
        if (OptionalIntegrations.MODULAR_GOLEMS.enabled()) {
            GolemPlugin.install(modBus);
        }
    }

    protected static void installCurios() {
        if (ModList.get().isLoaded("curios") && !ModList.get().isLoaded("cclayer")
            && !ModList.get().isLoaded("accessories_compat_layer")) {
            io.github.izakyl.folkways.core.shell.curios.CuriosIntegration.install();
        }
    }

    protected static void installTerminals() {
        if (ModList.get().isLoaded("toms_storage")) {
            TomsIntegration.install();
        }
        if (ModList.get().isLoaded("colossalchests")) {
            ChestsIntegration.install();
        }
    }

    protected static void installNetworks(IEventBus modBus) {
        if (ModList.get().isLoaded("refinedstorage")) {
            Rs2Bindings.install(modBus);
        }
        if (ModList.get().isLoaded("ae2")) {
            Ae2Integration.install(modBus);
        }
        if (ModList.get().isLoaded("refinedstorage") || ModList.get().isLoaded("ae2")) {
            modBus.addListener(NetworkPanel::register);
            NetworkPanel.install();
        }
        if (ModList.get().isLoaded("sophisticatedstorage")) {
            io.github.izakyl.folkways.core.shell.storage.sophisticated.StorageIntegration.install();
        }
        if (ModList.get().isLoaded("sophisticatedbackpacks")) {
            BackpacksIntegration.install();
        }
        if (ModList.get().isLoaded("storagedrawers")) {
            DrawersIntegration.install();
        }
        if (ModList.get().isLoaded("functionalstorage")) {
            FunctionalIntegration.install();
        }
    }

    protected static void registerCarvingConfigs() {
        ConfigRenames.register("folkways_carving-server.toml", CandBIntegration.CONFIG);
        ConfigRenames.register("folkways_chiselsandbits-server.toml", CandBIntegration.CONFIG);
    }

    protected static void installCarving(IEventBus modBus, ModContainer container) {
        if (OptionalIntegrations.CHISELS_AND_BITS.enabled()) {
            CandBIntegration.install(modBus, container);
        }
    }
}

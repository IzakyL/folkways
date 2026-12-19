package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.base.Ledger;
import io.github.izakyl.folkways.core.base.PlatformEvent;
import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.base.persist.upgrade.Upgrades;
import io.github.izakyl.folkways.core.build.BuildPlugin;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.card.net.CardNetwork;
import io.github.izakyl.folkways.core.colony.api.Cadence;
import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.charter.Invitations;
import io.github.izakyl.folkways.core.colony.internal.ColonyLookup;
import io.github.izakyl.folkways.core.colony.internal.ColonyMemberWrites;
import io.github.izakyl.folkways.core.colony.internal.ColonyRegistry;
import io.github.izakyl.folkways.core.colony.internal.ColonyRuntime;
import io.github.izakyl.folkways.core.colony.internal.Contributions;
import io.github.izakyl.folkways.core.colony.internal.WorkDecoratorRegistry;
import io.github.izakyl.folkways.core.combat.api.FireControl;
import io.github.izakyl.folkways.core.combat.api.StdBallistics;
import io.github.izakyl.folkways.core.command.combat.net.CombatNetwork;
import io.github.izakyl.folkways.core.effect.perk.GlobalPerks;
import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.facility.internal.FacilitySetup;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.FrontLifecycle;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.net.ColonyOverviews;
import io.github.izakyl.folkways.core.front.engine.net.UiPayloads;
import io.github.izakyl.folkways.core.front.ui.UiRegistrations;
import io.github.izakyl.folkways.core.front.ui.screen.ColonyShell;
import io.github.izakyl.folkways.core.front.ui.screen.PageKinds;
import io.github.izakyl.folkways.core.inventory.internal.PortHooks;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemQuery;
import io.github.izakyl.folkways.core.library.LibraryCommand;
import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.core.plan.api.WorkshopRecipes;
import io.github.izakyl.folkways.core.plan.internal.Refinements;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.resident.internal.EquipmentCoordinator;
import io.github.izakyl.folkways.core.resident.internal.PackKeepRegistry;
import io.github.izakyl.folkways.core.resident.internal.TaskToolLoans;
import io.github.izakyl.folkways.core.runtime.DebugHistory;
import io.github.izakyl.folkways.core.runtime.Labor;
import io.github.izakyl.folkways.core.runtime.RecentErrors;
import io.github.izakyl.folkways.core.shell.MobFitting;
import io.github.izakyl.folkways.core.shell.carts.upgrade.CartsUpgrades;
import io.github.izakyl.folkways.core.shell.chiselsandbits.upgrade.CarvingUpgrades;
import io.github.izakyl.folkways.core.shell.cookery.upgrade.CookeryUpgrades;
import io.github.izakyl.folkways.core.shell.crafting.TerminalPreferences;
import io.github.izakyl.folkways.core.shell.crafting.VanillaRecipes;
import io.github.izakyl.folkways.core.shell.create.upgrade.CreateUpgrades;
import io.github.izakyl.folkways.core.shell.golems.upgrade.GolemsUpgrades;
import io.github.izakyl.folkways.core.shell.warfare.upgrade.FirearmsUpgrades;
import io.github.izakyl.folkways.core.travel.api.Passages;
import io.github.izakyl.folkways.core.travel.internal.ColonyWays;
import io.github.izakyl.folkways.core.travel.internal.PathfindingLoad;
import io.github.izakyl.folkways.core.travel.internal.TickBudget;
import io.github.izakyl.folkways.core.upgrade.CoreUpgrades;
import io.github.izakyl.folkways.core.vocation.api.VocationGroup;
import io.github.izakyl.folkways.core.vocation.api.VocationSpec;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.vocation.internal.VocationRegistry;
import io.github.izakyl.folkways.core.work.api.Seating;
import io.github.izakyl.folkways.core.work.internal.HaulWork;
import io.github.izakyl.folkways.core.work.internal.KitRuleRegistry;
import io.github.izakyl.folkways.core.work.internal.LaborIncident;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import io.github.izakyl.folkways.core.world.internal.LocalGrounds;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;

public final class FolkwaysCoreMod implements ModInitializer {
    public static final String MOD_ID = "folkways_core";
    public static final String CORE_ID = MOD_ID;
    public static final String NETWORK_VERSION = FabricLoader.getInstance().getModContainer(CORE_ID)
        .orElseThrow().getMetadata().getVersion().getFriendlyString();

    private final Labor labor = new Labor();

    @Override
    public void onInitialize() {
        GameRuntime.install();
        io.github.izakyl.folkways.core.state.internal.ActionTools.register(
                io.github.izakyl.folkways.core.state.api.OperationRegistry.ACTIONS);
        io.github.izakyl.folkways.core.state.internal.StateTools.register(
                io.github.izakyl.folkways.core.state.api.StateRegistry.STATES);
        io.github.izakyl.folkways.core.state.internal.ReadTools.register(
                io.github.izakyl.folkways.core.state.api.QueryRegistry.READS);
        CoreUpgrades.register();
        io.github.izakyl.folkways.core.state.internal.FacilityStateEntries.install();
        BuildPlugin.install();
        PlayChannel.listen(channel -> {
            CombatNetwork.register(channel);
            CardNetwork.register(channel);
            UiPayloads.register(channel);
            TerminalPreferences.register(channel);
        });
        ColonyTopics.install(Facilities::topicPlace);
        ColonyTopics.install(Districts::topicPlace);
        CookeryUpgrades.register();
        CartsUpgrades.register();
        FirearmsUpgrades.register();
        CreateUpgrades.register();
        GolemsUpgrades.register();
        CarvingUpgrades.register();
        PortHooks.install();
        VocationRegistry.install();
        KitRuleRegistry.install();
        WorkDecoratorRegistry.install();
        WorkshopRecipes.install(Refinements::expand);
        EquipmentCoordinator.install();
        PackKeepRegistry.install();
        Labor.installLooseGoods();
        io.github.izakyl.folkways.core.work.internal.PickUp.install();
        TaskToolLoans.install();
        Seating.install();
        ColonyLookup.install();
        PathfindingLoad.install();
        BlockWatch.install();
        ColonyWays.install();
        LocalGrounds.install();
        MobFitting.install();
        FrontLifecycle.install();
        ColonyShell.register();
        PlatformModEvent.listen(Declaring.class, FrontLifecycle::declare);
        PlatformModEvent.listen(RegisteringUi.class, PageKinds::registerUi);
        VanillaRecipes.install();
        FacilitySetup.install();
        PlatformModEvent.listen(Declaring.class, FacilitySetup::declare);
        StdBallistics.install();
        PlatformModEvent.listen(Declaring.class, event -> event.colony(FireControl.ID, FireControl::install));
        PlatformModEvent.listen(Declaring.class, event ->
            event.vocation(HaulWork.SPEC.ordered(0).grouped(VocationGroup.TRANSPORT)));
        PlatformModEvent.listen(Declaring.class, event -> event.vocation(VocationSpec.of(Vocations.NETWORK_SERVICE)
            .grouped(VocationGroup.TRANSPORT).ordered(10).allowedByDefault(false)));

        // Fabric has no separate common setup phase. Complete all extension registrations
        // before opening the shared declaration and enrollment ledgers.
        for (var extension : FabricLoader.getInstance().getEntrypoints("folkways", ModInitializer.class)) {
            extension.onInitialize();
        }
        Upgrades.freeze();
        declareEverything();

        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
            LibraryCommand.registerCommands(dispatcher);
            Invitations.registerCommands(dispatcher);
        });
        ServerPlayConnectionEvents.JOIN.register((connection, sender, server) ->
            ColonyRegistry.get(server).rejectPlayer(connection.player));
        PlatformEvent.listen(LaborIncident.class, DebugHistory::incident);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            RecentErrors.install();
            ColonyRuntime.opened(server);
            labor.begin(server);
        });
        ServerTickEvents.END_SERVER_TICK.register(labor::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(Charters::tick);
        ServerWorldEvents.UNLOAD.register((server, level) -> HousingRooms.unload(level));
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
            Goods.forgetTags();
            ItemQuery.forget();
            ColonyFront.toolsReloaded();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(this::forgetServer);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            forgetServer(server);
            RecentErrors.uninstall();
        });
    }

    private static void declareEverything() {
        GlobalPerks.install(FolkwaysConfig::asceticAppetite);
        Ledger.open();
        try {
            new Declaring(Refinements::register,
                Contributions::urges, Contributions::colony).post();
        } finally {
            Ledger.close();
        }
        Relating relating = new Relating();
        try {
            relating.post();
        } finally {
            relating.close();
        }
        PerkPool.verify(Vocations.ids());
        Participations.verify(ResidentKinds.ids(), declared());
        ResidentKinds.verify();
        Enrollments.gather();
        UiRegistrations.gather();
    }

    private static Set<Stake> declared() {
        return Stream.of(
                Contributions.ids().stream().map(Stake::urge),
                Vocations.ids().stream().map(Stake::vocation),
                Passages.ids().stream().map(Stake::passage))
            .flatMap(stakes -> stakes)
            .collect(Collectors.toSet());
    }

    private void forgetServer(MinecraftServer server) {
        labor.shutdown();
        ColonyMemberWrites.forgetServer();
        TaskToolLoans.INSTANCE.clear();
        ColonyRuntime.closeAll(server);
        PathfindingLoad.forgetServer();
        TickBudget.forgetServer();
        ColonyOverviews.forgetServer();
        Cadence.forgetServer();
        ColonyFront.forgetAll();
        Shelves.forgetServer();
    }
}

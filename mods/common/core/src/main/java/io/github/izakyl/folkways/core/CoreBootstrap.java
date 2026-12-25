package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.base.Ledger;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.base.persist.upgrade.Upgrades;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.card.net.CardNetwork;
import io.github.izakyl.folkways.core.colony.api.Cadence;
import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import io.github.izakyl.folkways.core.colony.internal.ColonyLookup;
import io.github.izakyl.folkways.core.colony.internal.ColonyMemberWrites;
import io.github.izakyl.folkways.core.colony.internal.ColonyRuntime;
import io.github.izakyl.folkways.core.colony.internal.Contributions;
import io.github.izakyl.folkways.core.colony.internal.WorkDecoratorRegistry;
import io.github.izakyl.folkways.core.combat.api.Combatant;
import io.github.izakyl.folkways.core.combat.api.FireControl;
import io.github.izakyl.folkways.core.combat.api.LoadoutRegistry;
import io.github.izakyl.folkways.core.combat.weapon.api.ArmedCombatant;
import io.github.izakyl.folkways.core.combat.weapon.api.PersonalWeapons;
import io.github.izakyl.folkways.core.command.combat.net.CombatNetwork;
import io.github.izakyl.folkways.core.effect.perk.GlobalPerks;
import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.facility.api.Deposit;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.facility.api.FacilityRidePassage;
import io.github.izakyl.folkways.core.facility.api.Routines;
import io.github.izakyl.folkways.core.facility.internal.FacilitySetup;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.net.ColonyOverviews;
import io.github.izakyl.folkways.core.front.engine.net.UiPayloads;
import io.github.izakyl.folkways.core.front.ui.UiRegistrations;
import io.github.izakyl.folkways.core.inventory.internal.PortHooks;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemQuery;
import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.core.plan.api.WorkshopRecipes;
import io.github.izakyl.folkways.core.plan.internal.Refinements;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.resident.internal.EquipmentCoordinator;
import io.github.izakyl.folkways.core.resident.internal.PackKeepRegistry;
import io.github.izakyl.folkways.core.resident.internal.TaskToolLoans;
import io.github.izakyl.folkways.core.runtime.Labor;
import io.github.izakyl.folkways.core.runtime.RecentErrors;
import io.github.izakyl.folkways.core.shell.MobFitting;
import io.github.izakyl.folkways.core.shell.crafting.TerminalPreferences;
import io.github.izakyl.folkways.core.shell.crafting.VanillaRecipes;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.QueryRegistry;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.state.internal.ActionTools;
import io.github.izakyl.folkways.core.state.internal.ReadTools;
import io.github.izakyl.folkways.core.state.internal.StateTools;
import io.github.izakyl.folkways.core.store.StoreContent;
import io.github.izakyl.folkways.core.travel.api.Passages;
import io.github.izakyl.folkways.core.travel.internal.ColonyWays;
import io.github.izakyl.folkways.core.travel.internal.PathfindingLoad;
import io.github.izakyl.folkways.core.travel.internal.TickBudget;
import io.github.izakyl.folkways.core.vocation.api.VocationGroup;
import io.github.izakyl.folkways.core.vocation.api.VocationSpec;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.vocation.internal.VocationRegistry;
import io.github.izakyl.folkways.core.work.api.Placement;
import io.github.izakyl.folkways.core.work.api.Seating;
import io.github.izakyl.folkways.core.work.internal.Hands;
import io.github.izakyl.folkways.core.work.internal.HaulWork;
import io.github.izakyl.folkways.core.work.internal.KitRuleRegistry;
import io.github.izakyl.folkways.core.work.internal.PickUp;
import io.github.izakyl.folkways.core.work.support.walk.WalkSetup;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.internal.LocalGrounds;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.server.MinecraftServer;

/** Shared registration and lifecycle operations. Loaders choose when to invoke each phase. */
final class CoreBootstrap {
    private CoreBootstrap() {
    }

    static void registerState() {
        ActionTools.register(OperationRegistry.ACTIONS);
        StateTools.register(StateRegistry.STATES);
        ReadTools.register(QueryRegistry.READS);
    }

    static void registerPackets(PlayChannel channel) {
        CombatNetwork.register(channel);
        CardNetwork.register(channel);
        UiPayloads.register(channel);
        TerminalPreferences.register(channel);
    }

    static void installTopics() {
        ColonyTopics.install(Facilities::topicPlace);
        ColonyTopics.install(Districts::topicPlace);
    }

    static void installWork() {
        VocationRegistry.install();
        KitRuleRegistry.install();
        WorkDecoratorRegistry.install();
        WorkshopRecipes.install(Refinements::expand);
        EquipmentCoordinator.install();
        PackKeepRegistry.install();
        Labor.installLooseGoods();
        PickUp.install();
        TaskToolLoans.install();
        Seating.install();
    }

    static void installWorld() {
        ColonyLookup.install();
        PathfindingLoad.install();
        BlockWatch.install();
        ColonyWays.install();
        LocalGrounds.install();
        MobFitting.install();
    }

    static void installCombat() {
        WalkSetup.install();
        PersonalWeapons.install();
        LoadoutRegistry.install();
        Combatant.install(new ArmedCombatant());
    }

    static void installFacilities() {
        VanillaRecipes.install();
        FacilitySetup.install();
        // Wired here, as the work side already builds on the storage that facilities keep.
        Routines.register(new Deposit(PickUp::new));
    }

    static void forgetTags() {
        Goods.forgetTags();
        ItemQuery.forget();
    }

    static void declare(Declaring event) {
        event.colony(FireControl.ID, FireControl::install);
        declareBasics(event);
        event.vocation(HaulWork.SPEC.ordered(0).grouped(VocationGroup.TRANSPORT));
        event.vocation(VocationSpec.of(Vocations.NETWORK_SERVICE)
            .grouped(VocationGroup.TRANSPORT).ordered(10).allowedByDefault(false));
    }

    static void declareBasics(Declaring event) {
        WalkSetup.declare(event);
        StoreContent.declare(event);
        event.passage(new FacilityRidePassage(body -> new Hands(body, Placement.NOWHERE, ignored -> { }, List::of)));
    }

    static void openDeclarations() {
        Upgrades.freeze();
        GlobalPerks.install(FolkwaysConfig::asceticAppetite);
        Ledger.open();
        try {
            new Declaring(Refinements::register,
                Contributions::urges, Contributions::colony).post();
        } finally {
            Ledger.close();
        }
        PortHooks.installStores();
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

    static void start(MinecraftServer server, Labor labor) {
        RecentErrors.install();
        ColonyRuntime.opened(server);
        labor.begin(server);
    }

    static void stopLabor(MinecraftServer server, Labor labor) {
        labor.shutdown();
        ColonyMemberWrites.forgetServer();
        TaskToolLoans.INSTANCE.clear();
        ColonyRuntime.closeAll(server);
        WalkSetup.forgetServer();
        PathfindingLoad.forgetServer();
        TickBudget.forgetServer();
    }

    static void forgetServer(MinecraftServer server, Labor labor) {
        stopLabor(server, labor);
        ColonyOverviews.forgetServer();
        Cadence.forgetServer();
        ColonyFront.forgetAll();
        Shelves.forgetServer();
    }
}

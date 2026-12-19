package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.base.FolkwaysMixinPlugin;
import io.github.izakyl.folkways.core.base.Ledger;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.build.BuildPlugin;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.card.net.CardNetwork;
import io.github.izakyl.folkways.core.colony.api.Cadence;
import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import io.github.izakyl.folkways.core.colony.api.Settlements;
import io.github.izakyl.folkways.core.colony.charter.Invitations;
import io.github.izakyl.folkways.core.colony.internal.ColonyLookup;
import io.github.izakyl.folkways.core.colony.internal.ColonyMemberWrites;
import io.github.izakyl.folkways.core.colony.internal.ColonyRegistry;
import io.github.izakyl.folkways.core.colony.internal.ColonyRuntime;
import io.github.izakyl.folkways.core.colony.internal.WorkDecoratorRegistry;
import io.github.izakyl.folkways.core.combat.api.FireControl;
import io.github.izakyl.folkways.core.combat.api.StdBallistics;
import io.github.izakyl.folkways.core.command.RtsIntegration;
import io.github.izakyl.folkways.core.command.combat.net.CombatNetwork;
import io.github.izakyl.folkways.core.equipment.internal.EquipmentIntegration;
import io.github.izakyl.folkways.core.extension.ForgeDeclarations;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.facility.internal.FacilitySetup;
import io.github.izakyl.folkways.core.forge.ColonyBook;
import io.github.izakyl.folkways.core.forge.ColonyCommands;
import io.github.izakyl.folkways.core.forge.net.ForgePayloads;
import io.github.izakyl.folkways.core.front.ForgeFront;
import io.github.izakyl.folkways.core.front.ForgePanel;
import io.github.izakyl.folkways.core.front.engine.net.UiPayloads;
import io.github.izakyl.folkways.core.inventory.internal.PortHooks;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemQuery;
import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.core.plan.api.WorkshopRecipes;
import io.github.izakyl.folkways.core.plan.internal.Refinements;
import io.github.izakyl.folkways.core.resident.internal.FolkwaysAttachments;
import io.github.izakyl.folkways.core.resident.internal.TaskToolLoans;
import io.github.izakyl.folkways.core.runtime.DebugHistory;
import io.github.izakyl.folkways.core.runtime.Labor;
import io.github.izakyl.folkways.core.runtime.RecentErrors;
import io.github.izakyl.folkways.core.shell.accessories.AccessoriesIntegration;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.shell.carts.CartIntegration;
import io.github.izakyl.folkways.core.shell.carts.upgrade.CartsUpgrades;
import io.github.izakyl.folkways.core.shell.cbc.CbcIntegration;
import io.github.izakyl.folkways.core.shell.crafting.TerminalPreferences;
import io.github.izakyl.folkways.core.shell.chiselsandbits.CandBIntegration;
import io.github.izakyl.folkways.core.shell.chiselsandbits.upgrade.CarvingUpgrades;
import io.github.izakyl.folkways.core.shell.cookery.api.Appliances;
import io.github.izakyl.folkways.core.shell.cookery.api.RackPorts;
import io.github.izakyl.folkways.core.shell.cookery.oil.PlacedOilStore;
import io.github.izakyl.folkways.core.shell.cookery.tavern.TavernCabinets;
import io.github.izakyl.folkways.core.shell.cookery.upgrade.CookeryUpgrades;
import io.github.izakyl.folkways.core.shell.crafting.VanillaRecipes;
import io.github.izakyl.folkways.core.shell.create.CreateIntegration;
import io.github.izakyl.folkways.core.shell.create.upgrade.CreateUpgrades;
import io.github.izakyl.folkways.core.shell.curios.CuriosIntegration;
import io.github.izakyl.folkways.core.shell.epicfight.EpicFightIntegration;
import io.github.izakyl.folkways.core.shell.golems.GolemPlugin;
import io.github.izakyl.folkways.core.shell.golems.upgrade.GolemsUpgrades;
import io.github.izakyl.folkways.core.shell.storage.ForgeStorage;
import io.github.izakyl.folkways.core.shell.structure.CreateObstacles;
import io.github.izakyl.folkways.core.shell.tacz.TaczIntegration;
import io.github.izakyl.folkways.core.shell.toms.TomsIntegration;
import io.github.izakyl.folkways.core.shell.warfare.WarfareIntegration;
import io.github.izakyl.folkways.core.shell.warfare.upgrade.FirearmsUpgrades;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.QueryRegistry;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.state.internal.ActionTools;
import io.github.izakyl.folkways.core.state.internal.FacilityStateEntries;
import io.github.izakyl.folkways.core.state.internal.ReadTools;
import io.github.izakyl.folkways.core.state.internal.StateTools;
import io.github.izakyl.folkways.core.travel.internal.ColonyWays;
import io.github.izakyl.folkways.core.travel.internal.PathfindingLoad;
import io.github.izakyl.folkways.core.travel.internal.TickBudget;
import io.github.izakyl.folkways.core.upgrade.CoreUpgrades;
import io.github.izakyl.folkways.core.vocation.api.VocationGroup;
import io.github.izakyl.folkways.core.vocation.api.VocationSpec;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.Seating;
import io.github.izakyl.folkways.core.work.internal.KitRuleRegistry;
import io.github.izakyl.folkways.core.work.internal.PickUp;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.FieldSpawnEvents;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import io.github.izakyl.folkways.core.world.api.Structures;
import io.github.izakyl.folkways.core.world.internal.LocalGrounds;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(FolkwaysCoreMod.ID)
public final class FolkwaysCoreMod {
    public static final String ID = "folkways_core";
    public static final String MOD_ID = ID;
    public static final String CORE_ID = ID;
    public static final String NETWORK_VERSION = ModList.get().getModContainerById(ID)
        .orElseThrow().getModInfo().getVersion().toString();
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    public static final RegistryObject<Item> COLONY_BOOK = ITEMS.register("colony_book", ColonyBook::new);

    private final Labor labor = new Labor();

    public FolkwaysCoreMod(FMLJavaModLoadingContext context) {
        var bus = context.getModEventBus();
        Ledger.open();
        bus.addListener(this::finishLoading);
        context.registerConfig(ModConfig.Type.SERVER, FolkwaysConfig.SPEC);
        context.registerConfig(ModConfig.Type.CLIENT, FolkwaysClientConfig.SPEC);
        ITEMS.register(bus);
        ActionTools.register(OperationRegistry.ACTIONS);
        StateTools.register(StateRegistry.STATES);
        ReadTools.register(QueryRegistry.READS);
        CoreUpgrades.register();
        CookeryUpgrades.register();
        CartsUpgrades.register();
        FirearmsUpgrades.register();
        CreateUpgrades.register();
        CarvingUpgrades.register();
        GolemsUpgrades.register();
        FacilityStateEntries.install();
        ColonyTopics.install(Facilities::topicPlace);
        ColonyTopics.install(Districts::topicPlace);
        WorkshopRecipes.install(Refinements::expand);
        PortHooks.install();
        ForgeStorage.install(bus);
        KitRuleRegistry.install();
        WorkDecoratorRegistry.install();
        Labor.installLooseGoods();
        PickUp.install();
        Seating.install();
        ColonyLookup.install();
        PathfindingLoad.install();
        BlockWatch.install();
        LocalGrounds.install();
        ColonyWays.install();
        FolkwaysAttachments.register();
        ForgeDeclarations.install(bus);
        StdBallistics.install();
        bus.addListener(this::declare);
        RtsIntegration.install(bus);
        EquipmentIntegration.install(bus);
        var mods = ModList.get();
        if (mods.isLoaded("accessories")) {
            AccessoriesIntegration.install();
        }
        if (mods.isLoaded("curios") && !mods.isLoaded("cclayer") && !mods.isLoaded("accessories_compat_layer")) {
            CuriosIntegration.install();
        }
        if (mods.isLoaded("toms_storage")) {
            TomsIntegration.install();
        }
        if (OptionalIntegrations.CHISELS_AND_BITS.enabled()) {
            CandBIntegration.install(bus, context);
        }
        if (OptionalIntegrations.CREATE.enabled()) {
            CreateIntegration.install(bus, context);
            Structures.install(CreateObstacles.class, new CreateObstacles());
        }
        if (OptionalIntegrations.CBC.enabled()) {
            CbcIntegration.install();
        }
        if (OptionalIntegrations.MODULAR_GOLEMS.enabled()) {
            GolemPlugin.install(bus);
        }
        if (OptionalIntegrations.CARTS.enabled()) {
            CartIntegration.install();
        }
        if (OptionalIntegrations.TACZ.enabled()) {
            TaczIntegration.install(bus);
        }
        if (OptionalIntegrations.SUPERB_WARFARE.enabled()) {
            WarfareIntegration.install(bus);
        }
        if (OptionalIntegrations.EPIC_FIGHT.enabled()) {
            EpicFightIntegration.install(bus);
        }
        if (OptionalIntegrations.COOKERY.enabled()) {
            RackPorts.register();
            Appliances.register();
            PlacedOilStore.register();
        }
        if (OptionalIntegrations.TAVERN.enabled()) {
            TavernCabinets.register();
        }
        VanillaRecipes.install();
        FacilitySetup.install();
        bus.addListener(FacilitySetup::declare);
        BuildPlugin.install(bus);
        PlayChannel.listen(bus, channel -> {
            CombatNetwork.register(channel);
            CardNetwork.register(channel);
            UiPayloads.register(channel);
            TerminalPreferences.register(channel);
        });
        ForgeFront.install(bus);
        ForgePanel.install(bus);
        MinecraftForge.EVENT_BUS.addListener(this::start);
        MinecraftForge.EVENT_BUS.addListener(this::stopping);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
        MinecraftForge.EVENT_BUS.addListener(this::login);
        MinecraftForge.EVENT_BUS.addListener(DebugHistory::incident);
        MinecraftForge.EVENT_BUS.addListener((RegisterCommandsEvent event) ->
            Invitations.registerCommands(event.getDispatcher()));
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                labor.onServerTick(event.getServer());
            }
        });
        MinecraftForge.EVENT_BUS.addListener(FieldSpawnEvents::positionCheck);
        MinecraftForge.EVENT_BUS.addListener(FieldSpawnEvents::unload);
        MinecraftForge.EVENT_BUS.addListener(FieldSpawnEvents::unloadChunk);
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.level.LevelEvent.Unload event) ->
            HousingRooms.unload(event.getLevel()));
        MinecraftForge.EVENT_BUS.addListener(ColonyCommands::register);
        MinecraftForge.EVENT_BUS.addListener(ColonyBook::mark);
        MinecraftForge.EVENT_BUS.addListener(ColonyBook::stock);
        MinecraftForge.EVENT_BUS.addListener(this::tagsUpdated);
    }

    private void declare(Declaring event) {
        event.colony(FireControl.ID, FireControl::install);
        event.vocation(VocationSpec.of(Vocations.NETWORK_SERVICE)
            .grouped(VocationGroup.TRANSPORT).ordered(10).allowedByDefault(false));
    }

    private void finishLoading(FMLLoadCompleteEvent event) {
        event.enqueueWork(() -> {
            Ledger.close();
            FolkwaysMixinPlugin.logDegradations();
            ForgePayloads.register();
        });
    }

    private void start(ServerStartingEvent event) {
        MinecraftServer server = event.getServer();
        RecentErrors.install();
        ColonyRuntime.opened(server);
        server.getAllLevels().forEach(level -> Settlements.get(level).publishStores());
        labor.begin(server);
    }

    private void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ColonyRegistry.get(player.getServer()).rejectPlayer(player);
        }
    }

    private void stopping(ServerStoppingEvent event) {
        forget(event.getServer());
    }

    private void stopped(ServerStoppedEvent event) {
        forget(event.getServer());
        RecentErrors.uninstall();
    }

    private void forget(MinecraftServer server) {
        labor.shutdown();
        ColonyMemberWrites.forgetServer();
        TaskToolLoans.INSTANCE.clear();
        ColonyRuntime.closeAll(server);
        PathfindingLoad.forgetServer();
        TickBudget.forgetServer();
        Cadence.forgetServer();
        Shelves.forgetServer();
    }

    private void tagsUpdated(TagsUpdatedEvent event) {
        Goods.forgetTags();
        ItemQuery.forget();
    }
}

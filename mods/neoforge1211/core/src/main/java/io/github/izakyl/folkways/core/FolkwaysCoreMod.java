package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.base.persist.upgrade.ConfigRenames;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.shell.ae2.Ae2Integration;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.shell.carts.CartIntegration;
import io.github.izakyl.folkways.core.shell.carts.upgrade.CartsUpgrades;
import io.github.izakyl.folkways.core.shell.cbc.CbcIntegration;
import io.github.izakyl.folkways.core.shell.chiselsandbits.CandBIntegration;
import io.github.izakyl.folkways.core.shell.chiselsandbits.upgrade.CarvingUpgrades;
import io.github.izakyl.folkways.core.shell.colossalchests.ChestsIntegration;
import io.github.izakyl.folkways.core.shell.cookery.api.Appliances;
import io.github.izakyl.folkways.core.shell.cookery.api.RackPorts;
import io.github.izakyl.folkways.core.shell.cookery.oil.PlacedOilStore;
import io.github.izakyl.folkways.core.shell.cookery.tavern.TavernCabinets;
import io.github.izakyl.folkways.core.shell.cookery.upgrade.CookeryUpgrades;
import io.github.izakyl.folkways.core.shell.crafting.NetworkPanel;
import io.github.izakyl.folkways.core.shell.create.CreateIntegration;
import io.github.izakyl.folkways.core.shell.create.firefighting.ResidentSprayPacket;
import io.github.izakyl.folkways.core.shell.create.upgrade.CreateUpgrades;
import io.github.izakyl.folkways.core.shell.epicfight.EpicFightIntegration;
import io.github.izakyl.folkways.core.shell.golems.GolemPlugin;
import io.github.izakyl.folkways.core.shell.golems.upgrade.GolemsUpgrades;
import io.github.izakyl.folkways.core.shell.letitwalk.LetItWalkIntegration;
import io.github.izakyl.folkways.core.shell.mekanism.QioIntegration;
import io.github.izakyl.folkways.core.shell.rs2.Rs2Integration;
import io.github.izakyl.folkways.core.shell.storage.drawers.DrawersIntegration;
import io.github.izakyl.folkways.core.shell.storage.functional.FunctionalIntegration;
import io.github.izakyl.folkways.core.shell.storage.sophisticated.BackpacksIntegration;
import io.github.izakyl.folkways.core.shell.structure.CreateObstacles;
import io.github.izakyl.folkways.core.shell.structure.SableCopies;
import io.github.izakyl.folkways.core.shell.structure.SableObstacles;
import io.github.izakyl.folkways.core.shell.structure.SablePassage;
import io.github.izakyl.folkways.core.shell.structure.SableSpaces;
import io.github.izakyl.folkways.core.shell.tacz.TaczIntegration;
import io.github.izakyl.folkways.core.shell.toms.TomsIntegration;
import io.github.izakyl.folkways.core.shell.warfare.WarfareIntegration;
import io.github.izakyl.folkways.core.shell.warfare.upgrade.FirearmsUpgrades;
import io.github.izakyl.folkways.core.upgrade.CoreUpgrades;
import io.github.izakyl.folkways.core.world.api.FrameCopies;
import io.github.izakyl.folkways.core.world.api.Structures;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

@Mod(FolkwaysCoreMod.CORE_ID)
public final class FolkwaysCoreMod extends CoreLifecycle {
    public FolkwaysCoreMod(IEventBus modBus, ModContainer container) {
        CoreBootstrap.registerState();
        CoreUpgrades.register();
        registerState(modBus);
        CookeryUpgrades.register();
        CartsUpgrades.register();
        FirearmsUpgrades.register();
        CreateUpgrades.register();
        ConfigRenames.register("folkways_create-server.toml", CreateIntegration.CONFIG);
        if (ModList.get().isLoaded("createfirefightingadd")) {
            modBus.addListener(ResidentSprayPacket::register);
        }
        if (OptionalIntegrations.CREATE.enabled()) {
            CreateIntegration.install(modBus, container);
        }
        if (OptionalIntegrations.CBC.enabled()) {
            CbcIntegration.install();
        }
        if (OptionalIntegrations.LET_IT_WALK.enabled()) {
            LetItWalkIntegration.install();
        }
        if (OptionalIntegrations.TACZ.enabled()) {
            TaczIntegration.install(modBus);
        }
        if (OptionalIntegrations.SUPERB_WARFARE.enabled()) {
            WarfareIntegration.install(modBus);
        }
        if (OptionalIntegrations.COOKERY.enabled()) {
            RackPorts.register();
            Appliances.register();
            PlacedOilStore.register();
        }
        if (OptionalIntegrations.TAVERN.enabled()) {
            TavernCabinets.register();
        }
        if (OptionalIntegrations.CARTS.enabled()) {
            CartIntegration.install();
            NeoForge.EVENT_BUS.addListener((EntityTickEvent.Post event) -> CartIntegration.stockTick(event.getEntity()));
        }
        GolemsUpgrades.register();
        CarvingUpgrades.register();
        ConfigRenames.register("folkways_carving-server.toml", CandBIntegration.CONFIG);
        ConfigRenames.register("folkways_chiselsandbits-server.toml", CandBIntegration.CONFIG);
        if (OptionalIntegrations.MODULAR_GOLEMS.enabled()) {
            GolemPlugin.install(modBus);
        }
        if (OptionalIntegrations.EPIC_FIGHT.enabled()) {
            EpicFightIntegration.install(modBus);
        }
        if (OptionalIntegrations.CHISELS_AND_BITS.enabled()) {
            CandBIntegration.install(modBus, container);
        }
        installWork(container);
        fitTheShell(modBus);
        listen(modBus);
    }

    private static void fitTheShell(IEventBus modBus) {
        if (ModList.get().isLoaded("accessories")) {
            io.github.izakyl.folkways.core.shell.accessories.AccessoriesIntegration.install();
        }
        if (ModList.get().isLoaded("curios") && !ModList.get().isLoaded("cclayer")
            && !ModList.get().isLoaded("accessories_compat_layer")) {
            io.github.izakyl.folkways.core.shell.curios.CuriosIntegration.install();
        }
        if (ModList.get().isLoaded("fxntstorage")) {
            io.github.izakyl.folkways.core.shell.fxntstorage.StorageIntegration.install();
        }
        if (ModList.get().isLoaded("toms_storage")) {
            TomsIntegration.install();
        }
        if (ModList.get().isLoaded("colossalchests")) {
            ChestsIntegration.install();
        }
        if (ModList.get().isLoaded("mekanism")) {
            QioIntegration.install();
        }
        if (ModList.get().isLoaded("refinedstorage")) {
            Rs2Integration.install(modBus);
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
        if (ModList.get().isLoaded("sable")) {
            WorldSpaces.install(new SableSpaces());
            FrameCopies.install(new SableCopies());
            Structures.install(SableObstacles.class, new SableObstacles());
            modBus.addListener(Declaring.class, event -> event.passage(new SablePassage()));
        }
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) {
            io.github.izakyl.folkways.core.shell.WornGear.install();
        }
        CoreBootstrap.installWorld();
        if (ModList.get().isLoaded(CreateObstacles.CREATE_MOD_ID)) {
            Structures.install(CreateObstacles.class, new CreateObstacles());
        }
    }

}

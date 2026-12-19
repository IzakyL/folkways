package io.github.izakyl.folkways.core.shell.storage;

import io.github.izakyl.folkways.core.shell.crafting.NetworkPanel;
import io.github.izakyl.folkways.core.shell.storage.drawers.DrawersIntegration;
import io.github.izakyl.folkways.core.shell.storage.functional.FunctionalIntegration;
import io.github.izakyl.folkways.core.shell.storage.sophisticated.BackpacksIntegration;
import io.github.izakyl.folkways.core.shell.storage.sophisticated.StorageIntegration;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;

public final class ForgeStorage {
    private ForgeStorage() {
    }

    public static void install(IEventBus bus) {
        ModList mods = ModList.get();
        if (mods.isLoaded("colossalchests")) {
            io.github.izakyl.folkways.core.shell.colossalchests.ChestsIntegration.install();
        }
        if (mods.isLoaded("fxntstorage")) {
            io.github.izakyl.folkways.core.shell.fxntstorage.StorageIntegration.install();
        }
        if (mods.isLoaded("mekanism")) {
            io.github.izakyl.folkways.core.shell.mekanism.QioIntegration.install();
        }
        if (mods.isLoaded("ae2")) {
            io.github.izakyl.folkways.core.shell.ae2.Ae2Integration.install(bus);
        }
        if (mods.isLoaded("refinedstorage")) {
            io.github.izakyl.folkways.core.shell.rs2.Rs2Integration.install(bus);
        }
        if (mods.isLoaded("ae2") || mods.isLoaded("refinedstorage")) {
            bus.addListener(NetworkPanel::register);
            NetworkPanel.install();
        }
        if (mods.isLoaded("storagedrawers")) {
            DrawersIntegration.install();
        }
        if (mods.isLoaded("functionalstorage")) {
            FunctionalIntegration.install();
        }
        if (mods.isLoaded("sophisticatedstorage")) {
            StorageIntegration.install();
        }
        if (mods.isLoaded("sophisticatedbackpacks")) {
            BackpacksIntegration.install();
        }
    }
}

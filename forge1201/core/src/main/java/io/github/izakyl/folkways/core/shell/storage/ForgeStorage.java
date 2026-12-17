package io.github.izakyl.folkways.core.shell.storage;

import io.github.izakyl.folkways.core.shell.storage.drawers.DrawersIntegration;
import io.github.izakyl.folkways.core.shell.storage.functional.FunctionalIntegration;
import io.github.izakyl.folkways.core.shell.storage.sophisticated.BackpacksIntegration;
import io.github.izakyl.folkways.core.shell.storage.sophisticated.StorageIntegration;
import java.util.Objects;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

public final class ForgeStorage {
    private ForgeStorage() {
    }

    public static void install() {
        ModList mods = ModList.get();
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

    public static int hash(ItemStack stack) {
        return stack.isEmpty() ? 0 : Objects.hash(stack.getItem(), stack.getTag());
    }
}

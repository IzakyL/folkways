package io.github.izakyl.folkways.core.front.api.ui;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.CreativeModeTabSearchRegistry;

/** Refills the creative inventory's search trees after its tabs were rebuilt outside its own screen. */
final class CreativeSearch {
    private CreativeSearch() {
    }

    static void refresh() {
        Minecraft game = Minecraft.getInstance();
        for (var tab : CreativeModeTabs.allTabs()) {
            if (tab.hasSearchBar()) {
                List<ItemStack> items = List.copyOf(tab.getDisplayItems());
                game.populateSearchTree(CreativeModeTabSearchRegistry.getNameSearchKey(tab), items);
                game.populateSearchTree(CreativeModeTabSearchRegistry.getTagSearchKey(tab), items);
            }
        }
    }
}

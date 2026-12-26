package io.github.izakyl.folkways.core.front.api.ui;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.searchtree.SearchRegistry;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;

/** Refills the creative inventory's search trees after its tabs were rebuilt outside its own screen. */
final class CreativeSearch {
    private CreativeSearch() {
    }

    static void refresh() {
        Minecraft game = Minecraft.getInstance();
        List<ItemStack> items = List.copyOf(CreativeModeTabs.searchTab().getDisplayItems());
        game.populateSearchTree(SearchRegistry.CREATIVE_NAMES, items);
        game.populateSearchTree(SearchRegistry.CREATIVE_TAGS, items);
    }
}

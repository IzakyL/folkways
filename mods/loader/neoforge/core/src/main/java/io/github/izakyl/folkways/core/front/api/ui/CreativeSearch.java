package io.github.izakyl.folkways.core.front.api.ui;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.CreativeModeTabSearchRegistry;

/** Refills the creative inventory's search trees after its tabs were rebuilt outside its own screen. */
final class CreativeSearch {
    private CreativeSearch() {
    }

    static void refresh() {
        Minecraft game = Minecraft.getInstance();
        var trees = game.player.connection.searchTrees();
        for (var tab : CreativeModeTabs.allTabs()) {
            if (tab.hasSearchBar()) {
                List<ItemStack> items = List.copyOf(tab.getDisplayItems());
                trees.updateCreativeTooltips(game.level.registryAccess(), items,
                    CreativeModeTabSearchRegistry.getNameSearchKey(tab));
                trees.updateCreativeTags(items, CreativeModeTabSearchRegistry.getTagSearchKey(tab));
            }
        }
    }
}

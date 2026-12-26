package io.github.izakyl.folkways.core.front.api.ui;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;

/** Refills the creative inventory's search trees after its tabs were rebuilt outside its own screen. */
final class CreativeSearch {
    private CreativeSearch() {
    }

    static void refresh() {
        Minecraft game = Minecraft.getInstance();
        List<ItemStack> items = List.copyOf(CreativeModeTabs.searchTab().getDisplayItems());
        var trees = game.player.connection.searchTrees();
        trees.updateCreativeTooltips(game.level.registryAccess(), items);
        trees.updateCreativeTags(items);
    }
}

package io.github.izakyl.folkways.core.front.api.ui;

import com.mojang.logging.LogUtils;
import io.github.izakyl.folkways.core.base.ModBootstrap;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

// All tag rows for an item share its stack. Keep these translations only for the life of the picker.
final class ItemSearchDetails {

    private static final Logger LOGGER = LogUtils.getLogger();

    private final Map<ItemStack, List<String>> tooltips = new IdentityHashMap<>();
    @Nullable
    private Map<Item, List<String>> tabNames;

    List<String> tooltip(ItemStack stack) {
        return ModBootstrap.client() ? tooltips.computeIfAbsent(stack, Client::tooltip) : List.of();
    }

    List<String> tabs(ItemStack stack) {
        if (!ModBootstrap.client()) {
            return List.of();
        }
        if (tabNames == null) {
            tabNames = Client.tabs();
        }
        return tabNames.getOrDefault(stack.getItem(), List.of());
    }

    private static final class Client {

        static List<String> tooltip(ItemStack stack) {
            try {
                return ItemTooltip.lines(stack).stream().skip(1).map(Component::getString).toList();
            } catch (RuntimeException | LinkageError broken) {
                // A search asks every item, so one mod's broken tooltip must not take the screen down.
                LOGGER.debug("No tooltip to search for {}", stack.getItem(), broken);
                return List.of();
            }
        }

        static Map<Item, List<String>> tabs() {
            Minecraft game = Minecraft.getInstance();
            if (game.player == null || game.level == null) {
                return Map.of();
            }
            var connection = game.player.connection;
            var registries = game.level.registryAccess();
            boolean operator = game.player.canUseGameMasterBlocks() && game.options.operatorItemsTab().get();
            // Survival players may never have opened the creative inventory. If we populate its cache
            // first, the inventory will skip rebuilding its search trees, so refresh those too.
            if (CreativeModeTabs.tryRebuildTabContents(connection.enabledFeatures(), operator, registries)) {
                CreativeSearch.refresh();
            }
            Map<Item, List<String>> names = new IdentityHashMap<>();
            for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
                if (tab.getType() == CreativeModeTab.Type.CATEGORY) {
                    String name = tab.getDisplayName().getString();
                    tab.getSearchTabDisplayItems().stream().map(ItemStack::getItem).distinct()
                        .forEach(item -> names.computeIfAbsent(item, ignored -> new ArrayList<>()).add(name));
                }
            }
            return names;
        }
    }
}

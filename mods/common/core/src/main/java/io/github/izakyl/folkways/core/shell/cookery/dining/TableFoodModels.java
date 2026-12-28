package io.github.izakyl.folkways.core.shell.cookery.dining;

import io.github.izakyl.folkways.core.shell.cookery.api.KitchenBindings;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** The placed dish, rather than its deliberately flat inventory icon. */
public final class TableFoodModels {
    private TableFoodModels() { }

    public static BlockState placedDish(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && KitchenBindings.singleDish(item.getBlock())
            ? item.getBlock().defaultBlockState() : null;
    }
}

package io.github.izakyl.folkways.vanilla.wares;

import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;

final class CraftingInput extends TransientCraftingContainer {
    private CraftingInput(int width, int height, NonNullList<ItemStack> items) {
        super(new AbstractContainerMenu(null, -1) {
            @Override
            public boolean stillValid(Player player) {
                return false;
            }

            @Override
            public ItemStack quickMoveStack(Player player, int slot) {
                return ItemStack.EMPTY;
            }
        }, width, height, items);
    }

    static CraftingInput of(int width, int height, List<ItemStack> items) {
        var contents = NonNullList.<ItemStack>create();
        contents.addAll(items);
        return new CraftingInput(width, height, contents);
    }
}

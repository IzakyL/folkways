package io.github.izakyl.folkways.core.front.api.ui;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

final class ItemTooltip {
    private ItemTooltip() {
    }

    static List<Component> lines(ItemStack stack) {
        Minecraft game = Minecraft.getInstance();
        return stack.getTooltipLines(game.player, TooltipFlag.NORMAL);
    }
}

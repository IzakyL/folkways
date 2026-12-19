package io.github.izakyl.folkways.core.shell.cookery.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.items.IItemHandler;

public final class KitchenHardware {
    private KitchenHardware() {
    }

    public static TagKey<Item> tools() {
        return Tags.Items.TOOLS;
    }

    static void wear(ServerLevel level, LivingEntity user, ItemStack ignition) {
        ignition.hurtAndBreak(1, level, user, ignored -> {});
    }

    static SingleRecipeInput boardInput(ItemStack stack) {
        return new SingleRecipeInput(stack);
    }

    static IItemHandler handler(ServerLevel level, BlockPos pos) {
        return level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
    }
}

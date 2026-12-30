package io.github.izakyl.folkways.core.shell.cookery.api;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.SingleRecipeInput;

public final class KitchenHardware {
    private KitchenHardware() {
    }

    static SingleRecipeInput boardInput(ItemStack stack) {
        return new SingleRecipeInput(stack);
    }

    public static TagKey<Item> tools() {
        return KitchenBindings.tools();
    }

    static void wear(ServerLevel level, LivingEntity user, ItemStack ignition) {
        KitchenBindings.wear(level, user, ignition);
    }

    static boolean food(ItemStack stack) {
        return stack.has(DataComponents.FOOD);
    }
}

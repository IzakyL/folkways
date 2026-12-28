package io.github.izakyl.folkways.core.shell.cookery.api;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class KitchenHardware {
    private KitchenHardware() {
    }

    static SimpleContainer boardInput(ItemStack stack) {
        return new SimpleContainer(stack);
    }

    public static TagKey<Item> tools() {
        return KitchenBindings.tools();
    }

    static void wear(ServerLevel level, LivingEntity user, ItemStack ignition) {
        KitchenBindings.wear(level, user, ignition);
    }

    static boolean food(ItemStack stack) {
        return stack.isEdible();
    }
}

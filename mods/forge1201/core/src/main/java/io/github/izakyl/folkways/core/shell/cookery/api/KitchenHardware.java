package io.github.izakyl.folkways.core.shell.cookery.api;

import io.github.izakyl.folkways.core.facility.internal.CapabilityPorts;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.Tags;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

public final class KitchenHardware {
    private KitchenHardware() {
    }

    public static TagKey<Item> tools() {
        return Tags.Items.TOOLS;
    }

    static void wear(ServerLevel level, LivingEntity user, ItemStack ignition) {
        ignition.hurtAndBreak(1, user, ignored -> {});
    }

    static SimpleContainer boardInput(ItemStack stack) {
        return new SimpleContainer(stack);
    }

    static IItemHandler handler(ServerLevel level, BlockPos pos) {
        return CapabilityPorts.getCapability(level, ForgeCapabilities.ITEM_HANDLER, pos, null);
    }
}

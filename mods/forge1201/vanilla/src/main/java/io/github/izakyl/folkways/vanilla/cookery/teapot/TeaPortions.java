package io.github.izakyl.folkways.vanilla.cookery.teapot;

import com.github.ysbbbbbb.kaleidoscopecookery.crafting.container.TeapotContainer;
import com.github.ysbbbbbb.kaleidoscopecookery.item.TeapotItem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.capability.IFluidHandlerItem;

final class TeaPortions {
    private TeaPortions() {
    }

    static ItemStack peek(ServerLevel level, ItemStack pot) {
        return TeapotItem.getPourOut(pot);
    }

    static void pour(ServerLevel level, ItemStack pot) {
        TeapotItem.pourOut(pot);
    }

    static TeapotContainer input(ItemStack stack, ResourceLocation fluid) {
        return new TeapotContainer(stack, fluid);
    }

    static IFluidHandlerItem fluidHandler(ItemStack candidate) {
        return candidate.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElse(null);
    }
}

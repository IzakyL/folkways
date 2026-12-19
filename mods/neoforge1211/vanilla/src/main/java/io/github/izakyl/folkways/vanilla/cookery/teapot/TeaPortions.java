package io.github.izakyl.folkways.vanilla.cookery.teapot;

import com.github.ysbbbbbb.kaleidoscopecookery.crafting.container.TeapotInput;
import com.github.ysbbbbbb.kaleidoscopecookery.item.TeapotItem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;

final class TeaPortions {
    private TeaPortions() {
    }

    static ItemStack peek(ServerLevel level, ItemStack pot) {
        return TeapotItem.getPourOut(pot, level);
    }

    static void pour(ServerLevel level, ItemStack pot) {
        TeapotItem.pourOut(pot, level);
    }

    static TeapotInput input(ItemStack stack, ResourceLocation fluid) {
        return new TeapotInput(stack, fluid);
    }

    static IFluidHandlerItem fluidHandler(ItemStack candidate) {
        return candidate.getCapability(Capabilities.FluidHandler.ITEM);
    }
}

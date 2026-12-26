package io.github.izakyl.folkways.core.shell.cookery.mixin;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.ChoppingBoardBlockEntity;
import io.github.izakyl.folkways.core.shell.cookery.api.Appliances;
import io.github.izakyl.folkways.core.shell.cookery.api.KitchenBindings;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ChoppingBoardBlockEntity.class)
public abstract class FabricBoardMixin implements Appliances.BoardInput, KitchenBindings.Board {

    @Shadow(remap = false)
    private ItemStack result;
    @Shadow(remap = false) private ItemStack currentCutStack;

    @Override
    public ItemStack folkways$currentCutStack() {
        return currentCutStack;
    }

    @Override
    public boolean folkways$inputFree() {
        return result.isEmpty();
    }
}

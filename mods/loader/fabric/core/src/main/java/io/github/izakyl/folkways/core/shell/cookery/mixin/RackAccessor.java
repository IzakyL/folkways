package io.github.izakyl.folkways.core.shell.cookery.mixin;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.KitchenwareRacksBlockEntity;
import io.github.izakyl.folkways.core.shell.cookery.api.KitchenBindings;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = KitchenwareRacksBlockEntity.class, remap = false)
public interface RackAccessor extends KitchenBindings.RackSlots {
    @Override
    @Accessor("itemLeft")
    void folkways$setLeft(ItemStack stack);

    @Override
    @Accessor("itemRight")
    void folkways$setRight(ItemStack stack);
}

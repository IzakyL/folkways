package io.github.izakyl.folkways.core.front.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.izakyl.folkways.core.base.client.BookPreview;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ItemModelResolver.class)
abstract class BookPreviewMixin {
    @ModifyVariable(method = "updateForLiving", at = @At("HEAD"), argsOnly = true)
    private ItemStack folkways$predictedBook(ItemStack stack, @Local(argsOnly = true) LivingEntity owner) {
        return BookPreview.display(stack, owner);
    }
}

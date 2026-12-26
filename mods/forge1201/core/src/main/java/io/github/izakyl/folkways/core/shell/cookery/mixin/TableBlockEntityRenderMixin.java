package io.github.izakyl.folkways.core.shell.cookery.mixin;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.decoration.TableBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.client.render.block.TableBlockEntityRender;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.izakyl.folkways.core.shell.cookery.dining.TableServingRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.items.ItemStackHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = TableBlockEntityRender.class, remap = false)
public abstract class TableBlockEntityRenderMixin {
    @Redirect(method = "render(Lcom/github/ysbbbbbb/kaleidoscopecookery/blockentity/decoration/TableBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
        at = @At(value = "INVOKE", target = "Lcom/github/ysbbbbbb/kaleidoscopecookery/blockentity/decoration/TableBlockEntity;getItems()Lnet/minecraftforge/items/ItemStackHandler;"))
    private ItemStackHandler folkways$visibleServings(TableBlockEntity table) {
        var items = table.getItems();
        var compact = TableServingRenderer.compact(items.getSlots(), items::getStackInSlot);
        return compact == null ? items : new ItemStackHandler(compact);
    }

    @Redirect(method = "render(Lcom/github/ysbbbbbb/kaleidoscopecookery/blockentity/decoration/TableBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;m_269128_(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;IILcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;I)V"))
    private void folkways$renderPlacedDish(ItemRenderer renderer, ItemStack stack, ItemDisplayContext context,
                                         int light, int overlay, PoseStack pose, MultiBufferSource buffers,
                                         Level level, int seed) {
        TableServingRenderer.render(renderer, stack, context, light, overlay, pose, buffers, level, seed);
    }
}

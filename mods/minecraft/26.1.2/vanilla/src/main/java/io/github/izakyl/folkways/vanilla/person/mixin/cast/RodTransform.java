package io.github.izakyl.folkways.vanilla.person.mixin.cast;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ItemStackRenderState.LayerRenderState.class)
public interface RodTransform {
    @Invoker("applyTransform")
    void folkways$applyTransform(PoseStack.Pose pose);
}

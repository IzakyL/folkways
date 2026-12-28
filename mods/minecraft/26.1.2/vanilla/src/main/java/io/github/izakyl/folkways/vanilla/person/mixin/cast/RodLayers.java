package io.github.izakyl.folkways.vanilla.person.mixin.cast;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemStackRenderState.class)
public interface RodLayers {
    @Accessor("layers")
    ItemStackRenderState.LayerRenderState[] folkways$layers();
}

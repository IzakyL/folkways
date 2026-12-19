package io.github.izakyl.folkways.vanilla.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface TerminalBounds {
    @Accessor("leftPos")
    int folkways$left();

    @Accessor("topPos")
    int folkways$top();

    @Accessor("imageHeight")
    int folkways$height();
}

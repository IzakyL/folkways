package io.github.izakyl.folkways.core.command.client.mixin;

import java.util.List;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Screen.class)
public interface ScreenChildren {
    @Accessor("children")
    List<GuiEventListener> folkways$children();
}

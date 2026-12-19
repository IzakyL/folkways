package io.github.izakyl.folkways.core.command.client.mixin;

import io.github.izakyl.folkways.core.build.district.client.DistrictClient;
import io.github.izakyl.folkways.core.command.client.RtsClient;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "io.github.izakyl.folkways.core.front.client.OverheadScreen")
abstract class OverheadWidgetsMixin extends Screen {
    protected OverheadWidgetsMixin(Component title) {
        super(title);
    }

    // Mode changes rebuild the toolbar and clear both children and renderables outside Fabric's AFTER_INIT.
    @Inject(method = "init()V", at = @At("RETURN"))
    private void folkways$attachPanels(CallbackInfo callback) {
        Consumer<GuiEventListener> add = widget -> addRenderableWidget((AbstractWidget) widget);
        DistrictClient.attach(this, add);
        RtsClient.attach(this, add);
    }
}

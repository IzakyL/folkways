package io.github.izakyl.folkways.vanilla.toms;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

final class TerminalEvents {
    private TerminalEvents() {
    }

    static int left(AbstractContainerScreen<?> screen) {
        return screen.getGuiLeft();
    }

    static int top(AbstractContainerScreen<?> screen) {
        return screen.getGuiTop();
    }

    static int height(AbstractContainerScreen<?> screen) {
        return screen.getYSize();
    }

    static void install() {
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Init.Post.class, event ->
            TerminalGrid.initialize(event.getScreen()));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Pre.class, event ->
            TomsOrdersClient.beforeRender(event.getScreen(), event.getMouseX(), event.getMouseY()));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, event ->
            TomsOrdersClient.afterRender(event.getScreen(), event.getGuiGraphics(),
                event.getMouseX(), event.getMouseY(), event.getPartialTick()));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.MouseButtonPressed.Pre.class, event -> {
            if (TomsOrdersClient.pressed(event.getScreen(), event.getMouseX(), event.getMouseY(), event.getButton())) {
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, event ->
            TomsOrdersClient.mixIn());
        NeoForge.EVENT_BUS.addListener(ItemTooltipEvent.class, event ->
            TomsOrdersClient.tooltip(event.getItemStack(), event.getToolTip()));
    }
}

package io.github.izakyl.folkways.vanilla.toms;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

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
        MinecraftForge.EVENT_BUS.addListener((ScreenEvent.Init.Post event) ->
            TerminalGrid.initialize(event.getScreen()));
        MinecraftForge.EVENT_BUS.addListener((ScreenEvent.Render.Pre event) ->
            TomsOrdersClient.beforeRender(event.getScreen(), event.getMouseX(), event.getMouseY()));
        MinecraftForge.EVENT_BUS.addListener((ScreenEvent.Render.Post event) ->
            TomsOrdersClient.afterRender(event.getScreen(), event.getGuiGraphics(),
                event.getMouseX(), event.getMouseY(), event.getPartialTick()));
        MinecraftForge.EVENT_BUS.addListener((ScreenEvent.MouseButtonPressed.Pre event) -> {
            if (TomsOrdersClient.pressed(event.getScreen(), event.getMouseX(), event.getMouseY(), event.getButton())) {
                event.setCanceled(true);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ClientTickEvent event) -> {
            if (event.phase == net.minecraftforge.event.TickEvent.Phase.START) {
                TomsOrdersClient.mixIn();
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ItemTooltipEvent event) ->
            TomsOrdersClient.tooltip(event.getItemStack(), event.getToolTip()));
    }
}

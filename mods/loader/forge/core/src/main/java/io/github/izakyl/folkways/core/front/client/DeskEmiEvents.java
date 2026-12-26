package io.github.izakyl.folkways.core.front.client;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import dev.emi.emi.runtime.EmiDrawContext;
import dev.emi.emi.screen.EmiScreenManager;
import io.github.izakyl.folkways.core.front.ui.screen.Desk;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

// EMI 1.1's Forge hooks only handle container screens. The 1.20.1 LDLib desk has no inventory menu.
public final class DeskEmiEvents {
    private static Screen active;

    private DeskEmiEvents() {
    }

    @SubscribeEvent
    public static void render(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (!(screen instanceof ModularUIScreen) || Minecraft.getInstance().screen != screen
                || Desk.occupied(ModularUI.of(screen)).isEmpty()) {
            active = null;
            return;
        }
        if (active != screen) {
            EmiScreenManager.addWidgets(screen);
            active = screen;
        }
        var context = EmiDrawContext.wrap(event.getGuiGraphics());
        int x = event.getMouseX();
        int y = event.getMouseY();
        float delta = event.getPartialTick();
        EmiScreenManager.drawBackground(context, x, y, delta);
        EmiScreenManager.render(context, x, y, delta);
        EmiScreenManager.drawForeground(context, x, y, delta);
    }

    @SubscribeEvent
    public static void close(ScreenEvent.Closing event) {
        if (active == event.getScreen()) {
            active = null;
        }
    }

    @SubscribeEvent
    public static void press(ScreenEvent.MouseButtonPressed.Pre event) {
        if (active == event.getScreen()
                && EmiScreenManager.mouseClicked(event.getMouseX(), event.getMouseY(), event.getButton())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void drag(ScreenEvent.MouseDragged.Pre event) {
        if (active == event.getScreen()
                && EmiScreenManager.mouseDragged(event.getMouseX(), event.getMouseY(),
                    event.getMouseButton(), event.getDragX(), event.getDragY())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void release(ScreenEvent.MouseButtonReleased.Pre event) {
        if (active == event.getScreen()
                && EmiScreenManager.mouseReleased(event.getMouseX(), event.getMouseY(), event.getButton())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void scroll(ScreenEvent.MouseScrolled.Pre event) {
        if (active == event.getScreen()
                && EmiScreenManager.mouseScrolled(event.getMouseX(), event.getMouseY(), event.getScrollDelta())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void key(ScreenEvent.KeyPressed.Pre event) {
        if (active == event.getScreen()
                && EmiScreenManager.keyPressed(event.getKeyCode(), event.getScanCode(), event.getModifiers())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void type(ScreenEvent.CharacterTyped.Pre event) {
        if (active == event.getScreen()
                && EmiScreenManager.search.charTyped(event.getCodePoint(), event.getModifiers())) {
            event.setCanceled(true);
        }
    }
}

package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.izakyl.folkways.core.front.api.ui.Confirms;
import io.github.izakyl.folkways.core.front.api.ui.LonePanel;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
// A single panel over the game, opened from outside the colony panel and back to the screen it left.
public final class LonePanels {

    private static final float MIN_WIDTH = 160f;
    private static final float MIN_HEIGHT = 80f;

    private LonePanels() {
    }

    public static void open(String id, Component title, float width, float height, LonePanel.Body body) {
        open(id, title, width, height, body, false);
    }

    /**
     * An inspector over the game: as any lone panel, but a card the server opens next takes its place rather than
     * standing over it, so the inspector of what was just handed over becomes its card.
     */
    public static void openInspector(String id, Component title, float width, float height, LonePanel.Body body) {
        open(id, title, width, height, body, true);
    }

    /** What a card opening now goes back to: the screen under an inspector, which the card replaces. */
    public static Screen under(Screen screen) {
        return screen instanceof Held held && held.inspector ? held.parent : screen;
    }

    private static void open(String id, Component title, float width, float height, LonePanel.Body body,
            boolean inspector) {
        Minecraft minecraft = Minecraft.getInstance();
        Screen parent = minecraft.screen;
        Desk desk = new Desk();
        Window window = desk.panel(
            Window.of(id, title, 0f, 0f, width, height, MIN_WIDTH, MIN_HEIGHT));
        window.body().addChildren(body.build(window));
        window.setOnClose(() -> back(parent));
        window.onDismiss(() -> back(parent));
        desk.launchers();
        ModularUI ui = new ModularUI(UI.of(desk.root(),
            List.of(StylesheetManager.INSTANCE.getStylesheetSafe(StylesheetManager.MC),
                StylesheetManager.INSTANCE.getStylesheetSafe(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("folkways_core", "lss/desk.lss"))),
            screen -> screen), minecraft.player);
        minecraft.setScreen(new Held(ui, title, parent, inspector, window.frame()));
        window.open();
    }

    public static void openLauncher(String id) {
        Minecraft minecraft = Minecraft.getInstance();
        Screen parent = minecraft.screen;
        Desk desk = new Desk();
        desk.launchers();
        desk.onEmpty(() -> back(parent));
        Component title = Component.translatable("folkways.panel.title");
        ModularUI ui = new ModularUI(UI.of(desk.root(),
            List.of(StylesheetManager.INSTANCE.getStylesheetSafe(StylesheetManager.MC),
                StylesheetManager.INSTANCE.getStylesheetSafe(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("folkways_core", "lss/desk.lss"))),
            screen -> screen), minecraft.player);
        minecraft.setScreen(new Held(ui, title, parent, false, desk.root()));
        desk.launch(id);
    }

    private static void back(Screen parent) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof Held) {
            minecraft.setScreen(parent);
        }
    }

    private static final class Held extends ModularUIScreen {

        private final Screen parent;
        private final boolean inspector;
        private final UIElement confirms;

        private Held(ModularUI ui, Component title, Screen parent, boolean inspector,
                UIElement confirms) {
            super(ui, title);
            this.parent = parent;
            this.inspector = inspector;
            this.confirms = confirms;
        }

        // Enter presses what the panel is for, unless a field being typed in takes it.
        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            boolean enter = keyCode == InputConstants.KEY_RETURN
                || keyCode == InputConstants.KEY_NUMPADENTER;
            boolean typing = modularUI.getFocusedElement()
                instanceof TextField;
            if (enter && !typing && Confirms.press(confirms)) {
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        public void tick() {
            modularUI.tick();
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void onClose() {
            minecraft.setScreen(parent);
        }
    }
}

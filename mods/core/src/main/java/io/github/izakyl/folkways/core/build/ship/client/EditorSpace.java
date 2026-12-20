package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextArea;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.codeeditor.CodeEditor;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.izakyl.folkways.core.front.client.Overhead;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Full-screen overhead controls shared by the two isolated drawing scenes. */
final class EditorSpace extends ModularUIScreen {

    private final Screen parent;
    final ShipScene scene;
    private final EditorChrome chrome;
    private final Keys keys;
    private static final double EDGE_PAN = 3.0;
    private long last = -1;

    /** What an editor does with the keys the space leaves to it. */
    interface Keys {
        void fit();

        void undo();

        /** A key not taken by the camera, the layers or the key card; true when the editor used it. */
        boolean pressed(int keyCode, int modifiers);

        /** Whether something is held, so Shift places again rather than sinking the camera. */
        default boolean holding() {
            return false;
        }
    }

    EditorSpace(ModularUI ui, Component title, Screen parent, ShipScene scene, EditorChrome chrome, Keys keys) {
        super(ui, title);
        this.parent = parent;
        this.scene = scene;
        this.chrome = chrome;
        this.keys = keys;
    }

    @Override
    public void render(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = System.nanoTime();
        double seconds = last < 0 ? 0 : Math.min(0.1, (now - last) / 1e9);
        last = now;
        scene.advance(seconds);
        scene.pointer(mouseX, mouseY);
        if (!typing()) {
            fly(seconds);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        if (scene.resizing()) {
            int steps = scene.resizeSteps();
            String value = (steps > 0 ? "+" : "") + steps;
            int wide = font.width(value) + 8;
            int x = Math.min(mouseX + 12, width - wide - 2);
            int y = Math.clamp(mouseY - 7, 2, height - 16);
            graphics.fill(x, y, x + wide, y + 14, 0xE018242D);
            graphics.drawString(font, value, x + 4, y + 3, 0xFF000000 | ShipLook.PICKED);
        }
    }

    private boolean typing() {
        for (var focus = modularUI.getFocusedElement(); focus != null; focus = focus.getParent()) {
            if (focus instanceof TextField || focus instanceof TextArea || focus instanceof CodeEditor) {
                return true;
            }
        }
        return false;
    }

    private void fly(double seconds) {
        var options = minecraft.options;
        long handle = minecraft.getWindow().getWindow();
        double ahead;
        double aside;
        if (Overhead.edgeScroll()) {
            var window = minecraft.getWindow();
            double x = minecraft.mouseHandler.xpos();
            double y = minecraft.mouseHandler.ypos();
            boolean inside = minecraft.isWindowActive() && x >= 0 && y >= 0
                && x < window.getScreenWidth() && y < window.getScreenHeight();
            ahead = (key(handle, InputConstants.KEY_UP) || inside && y < EDGE_PAN ? 1 : 0)
                - (key(handle, InputConstants.KEY_DOWN) || inside && y >= window.getScreenHeight() - EDGE_PAN
                ? 1 : 0);
            aside = (key(handle, InputConstants.KEY_RIGHT) || inside && x >= window.getScreenWidth() - EDGE_PAN
                ? 1 : 0) - (key(handle, InputConstants.KEY_LEFT) || inside && x < EDGE_PAN ? 1 : 0);
        } else {
            ahead = (held(handle, options.keyUp) ? 1 : 0) - (held(handle, options.keyDown) ? 1 : 0);
            aside = (held(handle, options.keyRight) ? 1 : 0) - (held(handle, options.keyLeft) ? 1 : 0);
        }
        double climb = (held(handle, options.keyJump) ? 1 : 0)
            - (!keys.holding() && held(handle, options.keyShift) ? 1 : 0);
        scene.fly(ahead, aside, climb, seconds);
    }

    private static boolean held(long handle, net.minecraft.client.KeyMapping mapping) {
        return Overhead.held(mapping);
    }

    private static boolean key(long handle, int code) {
        return code > 0 && InputConstants.isKeyDown(handle, code);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        chrome.dismissOutside(x, y);
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == InputConstants.KEY_ESCAPE && chrome.closeMenu()) {
            return true;
        }
        if (!typing()) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                if (chrome.helpShown()) {
                    chrome.hideHelp();
                    return true;
                }
                if (keys.pressed(keyCode, modifiers)) {
                    return true;
                }
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
            if (keyCode == InputConstants.KEY_SLASH && hasShiftDown() || keyCode == InputConstants.KEY_F1) {
                chrome.toggleHelp();
                return true;
            }
            if (keyCode == InputConstants.KEY_X && modifiers == 0) {
                scene.layers.toggle(EditorLayers.Layer.WIRING);
                return true;
            }
            if (keyCode == InputConstants.KEY_F && modifiers == 0) {
                keys.fit();
                return true;
            }
            if (keyCode == InputConstants.KEY_Z && hasControlDown()) {
                keys.undo();
                return true;
            }
            if (keys.pressed(keyCode, modifiers)) {
                return true;
            }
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
    public void renderBackground(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY,
            float partialTick) {
        // The editor covers the whole screen; the world behind it is not dimmed for nothing.
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}

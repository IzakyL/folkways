package io.github.izakyl.folkways.core.base.client;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

public abstract class PanelScreen extends ModularUIScreen {
    protected PanelScreen(ModularUI ui, Component title) {
        super(ui, title);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        return keyPressed(event.key(), event.scancode(), event.modifiers());
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return super.keyPressed(new KeyEvent(keyCode, scanCode, modifiers));
    }
}

package io.github.izakyl.folkways.core.elementa.gui.holder;

import io.github.izakyl.folkways.core.elementa.gui.ui.ModularUI;
import io.github.izakyl.folkways.core.elementa.gui.ui.WidgetBoundary;
import net.minecraft.network.chat.Component;

public class ModularUIScreen extends WidgetBoundary.Host {
    public final ModularUI modularUI;

    public ModularUIScreen(ModularUI ui, Component title) {
        super(title);
        modularUI = ui;
    }

    @Override
    protected void init() {
        modularUI.setScreenAndInit(this);
        setFocused(addRenderableWidget(modularUI.getWidget()));
    }

    @Override
    public void tick() {
        modularUI.tick();
    }

    @Override
    public void removed() {
        modularUI.onRemoved();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

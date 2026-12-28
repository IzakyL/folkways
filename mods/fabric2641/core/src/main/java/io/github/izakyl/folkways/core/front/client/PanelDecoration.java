package io.github.izakyl.folkways.core.front.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

// The 26.4 screen accepts only widgets. Keep decorations in insertion order with
// the buttons they sit behind, with no target for the pointer or keyboard focus.
final class PanelDecoration extends AbstractWidget {
    private final Renderable draw;

    PanelDecoration(Renderable draw) {
        super(0, 0, 0, 0, Component.empty());
        this.draw = draw;
        active = false;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        draw.extractRenderState(graphics);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
    }
}

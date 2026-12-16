package io.github.izakyl.folkways.vanilla.toms;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

// A small window over a Tom's terminal, which stays drawn, dimmed, beneath it; closing it goes back to the terminal.
@OnlyIn(Dist.CLIENT)
abstract class TomsWindow extends Screen {

    private static final float ABOVE = 400f;

    protected final Screen terminal;
    protected final int panelWidth;
    protected final int panelHeight;
    protected int left;
    protected int top;

    TomsWindow(Screen terminal, Component title, int panelWidth, int panelHeight) {
        super(title);
        this.terminal = terminal;
        this.panelWidth = panelWidth;
        this.panelHeight = panelHeight;
    }

    @Override
    protected void init() {
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
    }

    @Override
    public void resize(Minecraft minecraft, int width, int height) {
        terminal.resize(minecraft, width, height);
        super.resize(minecraft, width, height);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        terminal.render(graphics, -1, -1, delta);
        graphics.pose().pushPose();
        graphics.pose().translate(0f, 0f, ABOVE);
        graphics.fill(0, 0, width, height, 0x70000000);
        TomsLook.panel(graphics, left, top, panelWidth, panelHeight);
        graphics.drawString(font, title, left + 8, top + (TomsLook.TITLE_HEIGHT - 8) / 2, TomsLook.TITLE, false);
        renderPanel(graphics, mouseX, mouseY, delta);
        super.render(graphics, mouseX, mouseY, delta);
        graphics.pose().popPose();
    }

    protected void renderPanel(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        // The terminal beneath is the background.
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(terminal);
        }
    }
}

package io.github.izakyl.folkways.vanilla.toms;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

// The pieces the terminal's order windows are drawn with, after Tom's own: its 16px icon buttons, and grey vanilla
// panels with dark unshadowed text.
@OnlyIn(Dist.CLIENT)
final class TomsLook {

    static final int TEXT = 0x404040;
    static final int QUIET = 0x6B6B6B;
    static final int WARN = 0xAA0000;

    private static final WidgetSprites SLOT_BUTTON = new WidgetSprites(
        ResourceLocation.fromNamespaceAndPath("toms_storage", "widget/slot_button"),
        ResourceLocation.fromNamespaceAndPath("toms_storage", "widget/slot_button_disabled"),
        ResourceLocation.fromNamespaceAndPath("toms_storage", "widget/slot_button_hovered"));

    private TomsLook() {
    }

    static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "toms/" + name);
    }

    /** A raised grey panel, as a vanilla container's background. */
    static void panel(GuiGraphics graphics, int x, int y, int width, int height) {
        int right = x + width;
        int bottom = y + height;
        graphics.fill(x + 1, y, right - 1, bottom, 0xFF000000);
        graphics.fill(x, y + 1, right, bottom - 1, 0xFF000000);
        graphics.fill(x + 1, y + 1, right - 1, bottom - 1, 0xFFC6C6C6);
        graphics.fill(x + 1, y + 1, right - 3, y + 3, 0xFFFFFFFF);
        graphics.fill(x + 1, y + 1, x + 3, bottom - 3, 0xFFFFFFFF);
        graphics.fill(x + 3, bottom - 3, right - 1, bottom - 1, 0xFF555555);
        graphics.fill(right - 3, y + 3, right - 1, bottom - 1, 0xFF555555);
    }

    /** A sunken 18px slot whose 16px inside starts at x + 1, y + 1. */
    static void slot(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + 18, y + 18, 0xFF373737);
        graphics.fill(x + 1, y + 1, x + 18, y + 18, 0xFFFFFFFF);
        graphics.fill(x + 1, y + 1, x + 17, y + 17, 0xFF8B8B8B);
    }

    /** A button drawn as one of Tom's 16px terminal buttons; its label is never drawn, only told. */
    static final class IconButton extends Button {
        private final Supplier<ResourceLocation> icon;
        private final Supplier<Component> hint;

        IconButton(Component label, Supplier<ResourceLocation> icon, Supplier<Component> hint, OnPress press) {
            super(0, 0, 16, 16, label, press, DEFAULT_NARRATION);
            this.icon = icon;
            this.hint = hint;
        }

        Component hint() {
            return hint.get();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            graphics.blitSprite(SLOT_BUTTON.get(active, isHoveredOrFocused()), getX(), getY(), width, height);
            graphics.blitSprite(icon.get(), getX(), getY(), width, height);
        }

        /** Its hint beside the cursor while hovered, as Tom's buttons tell theirs. */
        void renderHint(GuiGraphics graphics, int mouseX, int mouseY) {
            if (visible && isMouseOver(mouseX, mouseY)) {
                graphics.renderTooltip(Minecraft.getInstance().font,
                    Minecraft.getInstance().font.split(hint.get(), 200), mouseX, mouseY);
            }
        }
    }

    /** A line of text that tests and narration can read by its label: dark, unshadowed, never pressed. */
    static final class Text extends AbstractWidget {
        private final int color;
        private final boolean right;

        Text(int x, int y, int width, Component text, int color, boolean right) {
            super(x, y, width, 9, text);
            this.color = color;
            this.right = right;
            active = false;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            var font = Minecraft.getInstance().font;
            String shown = font.plainSubstrByWidth(getMessage().getString(), width);
            int x = right ? getX() + width - font.width(shown) : getX();
            graphics.drawString(font, shown, x, getY(), color, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return false;
        }
    }
}

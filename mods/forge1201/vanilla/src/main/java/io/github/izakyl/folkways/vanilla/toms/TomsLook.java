package io.github.izakyl.folkways.vanilla.toms;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

// The pieces the terminal's order windows are drawn with: Tom's own 16px icon buttons, on the dark glass plate every
// Folkways window stands on, with light unshadowed text.
@OnlyIn(Dist.CLIENT)
final class TomsLook {

    static final int TEXT = Inks.TEXT;
    static final int TITLE = Inks.TITLE;
    static final int QUIET = Inks.QUIET;
    static final int WARN = Inks.BAD;
    /** How tall the strip a window's title stands in is. */
    static final int TITLE_HEIGHT = 18;

    private TomsLook() {
    }

    static ResourceLocation sprite(String name) {
        return new ResourceLocation("folkways_vanilla", "textures/gui/sprites/toms/" + name + ".png");
    }

    /** A flat translucent plate, as in the overhead view. */
    static void panel(GuiGraphics graphics, int x, int y, int width, int height) {
        int right = x + width;
        int bottom = y + height;
        graphics.fill(x, y, right, bottom, Math.round(Window.plateOpacity() * 255.0F) << 24);
    }

    /** A dark 18px well whose 16px inside starts at x + 1, y + 1. */
    static void slot(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + 18, y + 18, 0x50FFFFFF);
        graphics.fill(x + 1, y + 1, x + 17, y + 17, 0x80000000);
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
            int left = getX();
            int top = getY();
            ResourceLocation image = icon.get();
            if (image.getNamespace().equals("toms_storage")) {
                // The deny button occupies the first 16px square on Tom's Forge filter sheet.
                graphics.blit(image, left, top, 0, 0, width, height);
            } else {
                graphics.fill(left, top, left + width, top + height, active ? 0xffbababa : 0xff555555);
                graphics.renderOutline(left, top, width, height, isHoveredOrFocused() ? 0xffffffff : 0xff363636);
                graphics.blit(image, left, top, 0, 0, width, height, 16, 16);
            }
        }

        /** Its hint beside the cursor while hovered, as Tom's buttons tell theirs. */
        void renderHint(GuiGraphics graphics, int mouseX, int mouseY) {
            if (visible && isMouseOver(mouseX, mouseY)) {
                graphics.renderTooltip(Minecraft.getInstance().font,
                    Minecraft.getInstance().font.split(hint.get(), 200), mouseX, mouseY);
            }
        }
    }

    /** A line of text that tests and narration can read by its label: unshadowed, never pressed. */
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

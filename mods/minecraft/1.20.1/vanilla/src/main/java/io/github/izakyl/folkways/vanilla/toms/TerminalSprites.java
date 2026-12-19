package io.github.izakyl.folkways.vanilla.toms;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.resources.ResourceLocation;

final class TerminalSprites {
    static final ResourceLocation DENY = new ResourceLocation("toms_storage", "textures/gui/filter_buttons.png");

    private TerminalSprites() {
    }

    static ResourceLocation sprite(String name) {
        return new ResourceLocation("folkways_vanilla", "textures/gui/sprites/toms/" + name + ".png");
    }

    static void draw(GuiGraphics graphics, Button button, ResourceLocation image) {
        int left = button.getX();
        int top = button.getY();
        int width = button.getWidth();
        int height = button.getHeight();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (image.getNamespace().equals("toms_storage")) {
            // The deny button occupies the first 16px square on Tom's Forge filter sheet.
            graphics.blit(image, left, top, 0, 0, width, height);
        } else {
            graphics.fill(left, top, left + width, top + height, button.active ? 0xffbababa : 0xff555555);
            graphics.renderOutline(left, top, width, height, button.isHoveredOrFocused() ? 0xffffffff : 0xff363636);
            graphics.blit(image, left, top, 0, 0, width, height, 16, 16);
        }
    }
}

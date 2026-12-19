package io.github.izakyl.folkways.vanilla.toms;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.resources.ResourceLocation;

final class TerminalSprites {
    static final ResourceLocation DENY = ResourceLocation.fromNamespaceAndPath("toms_storage", "icons/deny");
    private static final WidgetSprites SLOT_BUTTON = new WidgetSprites(
        ResourceLocation.fromNamespaceAndPath("toms_storage", "widget/slot_button"),
        ResourceLocation.fromNamespaceAndPath("toms_storage", "widget/slot_button_disabled"),
        ResourceLocation.fromNamespaceAndPath("toms_storage", "widget/slot_button_hovered"));

    private TerminalSprites() {
    }

    static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "toms/" + name);
    }

    static void draw(GuiGraphics graphics, Button button, ResourceLocation image) {
        int left = button.getX();
        int top = button.getY();
        int width = button.getWidth();
        int height = button.getHeight();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blitSprite(SLOT_BUTTON.get(button.active, button.isHoveredOrFocused()), left, top, width, height);
        graphics.blitSprite(image, left, top, width, height);
    }
}

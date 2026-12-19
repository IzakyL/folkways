package io.github.izakyl.folkways.core.elementa.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Draw with Minecraft's active language and resource-pack font. */
public final class LDLibFonts {
    private LDLibFonts() {
    }

    public static Font font() {
        return Minecraft.getInstance().font;
    }

    public static void drawText(GuiGraphics graphics, Font font, Component text, float x, float y,
                                int color, boolean shadow) {
        drawText(graphics, font, text.getVisualOrderText(), x, y, color, shadow);
    }

    public static void drawText(GuiGraphics graphics, Font font, FormattedCharSequence text, float x, float y,
                                int color, boolean shadow) {
        // Snap the origin after scaling. A half-texel offset can hide the top row of a glyph.
        var matrix = graphics.pose().last().pose();
        float left = whole(x, matrix.m00(), matrix.m30());
        float top = whole(y, matrix.m11(), matrix.m31());
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(left, top, 0);
            graphics.drawString(font, text, 0, 0, color, shadow);
        } finally {
            graphics.pose().popPose();
        }
    }

    private static float whole(float at, float scale, float offset) {
        if (scale == 0) {
            return at;
        }
        double pixels = Minecraft.getInstance().getWindow().getGuiScale();
        double screen = (scale * at + offset) * pixels;
        return at + (float) ((Math.round(screen) - screen) / pixels / scale);
    }
}

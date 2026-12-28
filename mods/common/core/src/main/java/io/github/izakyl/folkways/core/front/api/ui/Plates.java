package io.github.izakyl.folkways.core.front.api.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * The plate every card stands on, in a window, a menu, a line beside the pointer or over a facility in the world: one
 * flat, square-cornered sheet of the desk's dark glass ({@link Inks#PLATE}), with no outline, as see-through as the
 * player's text background setting asks but never so much that bright ground washes out its words. Cards drawn by
 * hand take their plate, padding and line pitch from here, so they read as the windows' kin.
 */
public final class Plates {
    /** A plate's opacity before the player's text background setting, and the least it hides of the world. */
    public static final float OPACITY = 0.8F;
    public static final float FLOOR = 0.8F;
    /** The faint plate of a resident's name over their head, which should not hide the resident. */
    public static final float FAINT = 0.4F;
    /** How far a plate drawn by hand reaches beyond its words, across and up and down, in GUI pixels. */
    public static final int PAD_X = 4;
    public static final int PAD_Y = 3;
    /** How far apart lines of words stand. */
    public static final int LINE = 10;

    private Plates() {
    }

    /** How much of the world a plate hides on this client. */
    public static float opacity() {
        return Math.max(FLOOR, Minecraft.getInstance().options.getBackgroundOpacity(OPACITY));
    }

    /** The plate's colour at this opacity. */
    public static int color(float opacity) {
        return Math.round(Mth.clamp(opacity, 0.0F, 1.0F) * 255.0F) << 24 | Inks.PLATE & 0xFFFFFF;
    }

    /** Lays a plate over the rectangle of the screen. */
    public static void fill(GuiGraphics graphics, int x0, int y0, int x1, int y1) {
        graphics.fill(x0, y0, x1, y1, color(opacity()));
    }
}

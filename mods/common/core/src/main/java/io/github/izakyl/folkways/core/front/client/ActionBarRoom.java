package io.github.izakyl.folkways.core.front.client;

import java.util.Optional;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;

/**
 * Where the game's action bar shows a message the server sent, such as "Taken into the colony", while it shows: the
 * world's cards keep out of it, so neither is drawn over the other.
 */
public final class ActionBarRoom {
    /** How long a message stands, its fade included: the game's three seconds and a little more. */
    private static final long SHOWN_MS = 3500L;
    /** How far above the bottom of the screen the game centres the message's line, and the margin kept about it. */
    private static final int ABOVE_BOTTOM = 68;
    private static final int MARGIN = 3;

    private static long shownAt;
    private static int width;

    private ActionBarRoom() {
    }

    static void said(Component message) {
        shownAt = Util.getMillis();
        width = Minecraft.getInstance().font.width(message);
    }

    /** The action bar's message on screen now, in GUI pixels; empty when none shows. */
    static Optional<ScreenRectangle> taken(Minecraft minecraft) {
        if (width <= 0 || Util.getMillis() - shownAt > SHOWN_MS) {
            return Optional.empty();
        }
        int screenWidth = minecraft.getWindow().getGuiScaledWidth();
        int top = minecraft.getWindow().getGuiScaledHeight() - ABOVE_BOTTOM - 4 - MARGIN;
        return Optional.of(new ScreenRectangle(screenWidth / 2 - width / 2 - MARGIN, top, width + 2 * MARGIN,
            minecraft.font.lineHeight + 2 * MARGIN));
    }
}

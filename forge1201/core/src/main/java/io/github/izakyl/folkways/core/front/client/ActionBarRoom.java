package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.Optional;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.ClientChatReceivedEvent;

/**
 * Where the game's action bar shows a message the server sent, such as "Taken into the colony", while it shows: the
 * world's cards keep out of it, so neither is drawn over the other.
 */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, value = Dist.CLIENT)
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

    @SubscribeEvent
    public static void said(ClientChatReceivedEvent.System event) {
        if (event.isOverlay()) {
            shownAt = Util.getMillis();
            width = Minecraft.getInstance().font.width(event.getMessage());
        }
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

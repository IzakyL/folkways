package io.github.izakyl.folkways.core.front.api.ui;

import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * What a shape drawn is about to become, before it is handed over: its name, what can be set, what it would affect
 * and what can be done with it, with Enter pressing what it is for ({@link Confirms}). It stands beside the world
 * while it is open, so what it would build can be seen as it is set: beside the shape in the view from above,
 * in a panel of its own in the player's own eyes. Once it is confirmed the new facility's card takes its place.
 */
@OnlyIn(Dist.CLIENT)
public final class Inspector {
    private static LonePanel.Opener held = LonePanel::open;

    private Inspector() {
    }

    public static void install(LonePanel.Opener opener) {
        held = opener;
    }

    public static void open(String id, Component title, float width, float height, LonePanel.Body body) {
        held.open(id, title, width, height, body);
    }
}

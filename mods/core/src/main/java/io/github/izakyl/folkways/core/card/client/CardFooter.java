package io.github.izakyl.folkways.core.card.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import io.github.izakyl.folkways.core.card.net.CardStatus;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.client.DockCards;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * What stands under a card outside the view from above: the button that shows the facility on the map, there while
 * the card says where it is in this world.
 */
public final class CardFooter {
    static final String KEY = "folkways.card.on_map";

    private CardFooter() {
    }

    /** The card drawn into a window's body over this footer; the pane draws into the element given back. */
    public static UIElement holder() {
        return new UIElement().layout(layout -> layout.widthPercent(100).flexGrow(1).flexShrink(1).minHeight(0));
    }

    /** The body a pane drawn into {@code holder} stands in, over the strip that shows it on the map. */
    public static UIElement around(UIElement holder, CardPane pane) {
        Button map = new Button().setText(Component.translatable(KEY));
        map.style(style -> style.tooltips(Component.translatable(KEY + ".tip")));
        map.setOnClick(event -> pane.status().ifPresent(CardFooter::show));
        Tokens.name(map, KEY);
        UIElement strip = Rows.actions(map);
        strip.layout(layout -> layout.flexShrink(0));
        strip.setDisplay(false);
        strip.addEventListener(UIEvents.TICK, event -> strip.setDisplay(pane.status().filter(CardFooter::here)
            .isPresent()));
        UIElement page = Rows.page().addChildren(holder, strip);
        page.layout(layout -> layout.flexGrow(1).flexShrink(1).minHeight(0));
        return page;
    }

    private static boolean here(CardStatus status) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && status.site()
            .filter(at -> at.dimension().equals(minecraft.level.dimension())).isPresent();
    }

    private static void show(CardStatus status) {
        status.site().ifPresent(at -> DockCards.onMap(status.colony(), status.facility(), at));
    }
}

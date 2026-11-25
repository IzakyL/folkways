package io.github.izakyl.folkways.core.command.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import io.github.izakyl.folkways.core.card.client.CommandButton;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;

/**
 * The framed crew group a vehicle's and a facility's command card share: a row of crew commands (call the crew, let
 * it go) and the setting that lets it go on its own when idle.
 */
final class CrewGroup {
    static final int GAP = 2;
    /** The framed group's padding and gap around its row of buttons, and its share of the page's gap. */
    static final float ROW = CommandButton.SIZE + 6 + 5;
    static final float TOGGLE = 18;
    static final float NOTE = 12;

    private CrewGroup() {
    }

    static UIElement frame(String token) {
        UIElement crew = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.COLUMN)
            .widthPercent(100).paddingAll(3).gapAll(3).flexShrink(0));
        crew.addClass("folkways_card");
        Tokens.name(crew, token);
        return crew;
    }

    static UIElement row() {
        UIElement row = Rows.strip();
        row.layout(layout -> layout.gapAll(GAP).flexWrap(FlexWrap.NO_WRAP));
        return row;
    }

    static Toggle releaseIdle(String token, Component text, Component tip, boolean on, Consumer<Boolean> changed) {
        Toggle release = new Toggle().setText(text);
        Tokens.name(release, token);
        release.setOn(on, false);
        release.style(style -> style.tooltips(tip));
        release.setOnToggleChanged(changed::accept);
        return release;
    }
}

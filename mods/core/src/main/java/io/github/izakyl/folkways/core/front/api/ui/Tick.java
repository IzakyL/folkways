package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** What is only on or off: a box, ticked while it is on. A choice of two that both have names is an {@link EitherSwitch}. */
public final class Tick {
    /** The box, and the gap to its name. */
    private static final int BOX = 14;
    private static final int GAP = 3;

    private Tick() {
    }

    /** How wide a named box is. */
    public static float width(Component name) {
        return BOX + GAP + Minecraft.getInstance().font.width(name);
    }

    /** A box whose name stands elsewhere on its line. */
    public static Toggle bare() {
        Toggle box = new Toggle().noText();
        box.layout(layout -> layout.flexShrink(0));
        return box;
    }

    /** A box with its name after it, which switches it as well; {@code taken} hears each press. */
    public static Toggle named(String token, Component name, BooleanConsumer taken) {
        Toggle box = bare();
        // The toggle's own label takes no width of its own in a column.
        Label label = Rows.value(name);
        label.layout(layout -> layout.flexShrink(0).marginLeft(GAP));
        label.addEventListener(UIEvents.CLICK, event -> {
            if (event.button == 0 && box.isActive()) {
                box.setOn(!box.isOn());
            }
        });
        box.addChildren(label);
        box.setOnToggleChanged(taken);
        Tokens.name(box, token);
        return box;
    }
}

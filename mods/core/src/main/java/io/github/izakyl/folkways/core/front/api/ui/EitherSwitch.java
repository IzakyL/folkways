package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Switch;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.network.chat.Component;

/** A choice of two as a sliding switch between their names; the name on the side it stands at is the bright one. */
public final class EitherSwitch extends UIElement {
    private static final String FOLLOWING = "folkways_following";

    private final Label left;
    private final Label right;
    private final Switch knob;

    /** {@code token} names the switch; {@code taken} hears a press, true for the right side. */
    public EitherSwitch(String token, Component left, Component right, BooleanConsumer taken) {
        layout(layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(Rows.GAP)
            .flexShrink(1).minWidth(0));
        knob = sliding(token, taken);
        this.left = side(left, token + ".left", false);
        this.right = side(right, token + ".right", true);
        addChildren(this.left, knob, this.right);
        mark(false, false);
    }

    private static Switch sliding(String token, BooleanConsumer taken) {
        Switch knob = new Switch();
        knob.layout(layout -> layout.flexShrink(0));
        knob.addClass("folkways_switch");
        knob.setOnSwitchChanged(taken);
        Tokens.name(knob, token);
        return knob;
    }

    /** Sets a switch without telling anyone, dim while it only shows what the level above has set. */
    private static void mark(Switch knob, boolean on, boolean following) {
        knob.setOn(on, false);
        if (following) {
            knob.addClass(FOLLOWING);
        } else {
            knob.removeClass(FOLLOWING);
        }
    }

    private Label side(Component words, String token, boolean on) {
        Label label = Rows.value(words);
        label.addEventListener(UIEvents.CLICK, event -> {
            if (event.button == 0 && knob.isOn() != on) {
                knob.setOn(on);
            }
        });
        Tokens.name(label, token);
        return label;
    }

    public void mark(boolean on, boolean following) {
        mark(knob, on, following);
        ink(left, !on, following);
        ink(right, on, following);
    }

    private static void ink(Label side, boolean chosen, boolean following) {
        side.textStyle(style -> style.textColor(!chosen ? Inks.PALE : following ? Inks.QUIET : Inks.TITLE));
    }
}

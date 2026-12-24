package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * A button for what cannot be taken back, deleting or pulling down: the first press only arms it, saying to press
 * again, and the second, while it is armed, does it. It disarms itself after a few seconds. No dialog stands in the
 * way of the world.
 */
@OnlyIn(Dist.CLIENT)
public final class TwoStep {
    /** How long a first press stays armed. */
    public static final long ARMED_MS = 3000L;
    public static final String AGAIN = "folkways.action.press_again";

    private TwoStep() {
    }

    public static Button of(Component label, Runnable confirmed) {
        Button press = new Button().setText(label);
        press.addClass("folkways_danger");
        long[] armedAt = {0L};
        press.style(style -> style.tooltips(Component.translatable(AGAIN + ".tip")
            .withStyle(ChatFormatting.GRAY)));
        press.setOnClick(event -> {
            if (armed(armedAt[0])) {
                armedAt[0] = 0L;
                press.setText(label);
                confirmed.run();
                return;
            }
            armedAt[0] = Util.getMillis();
            press.setText(again());
        });
        press.addEventListener(UIEvents.TICK, event -> {
            if (armedAt[0] != 0L && !armed(armedAt[0])) {
                armedAt[0] = 0L;
                press.setText(label);
            }
        });
        return press;
    }

    /** Whether a first press made then is still armed. */
    public static boolean armed(long at) {
        return at != 0L && Util.getMillis() - at < ARMED_MS;
    }

    /** What an armed button says. */
    public static Component again() {
        return Component.translatable(AGAIN).withStyle(ChatFormatting.RED);
    }
}

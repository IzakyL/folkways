package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The button of an inspector that Enter presses: what the inspector is for, handing the shape over, filing the order.
 * Its host presses the first one marked that can be pressed now.
 */
@OnlyIn(Dist.CLIENT)
public final class Confirms {
    private static final Map<UIElement, Runnable> MARKED = new WeakHashMap<>();

    private Confirms() {
    }

    /** Marks the button Enter presses, doing what its click does; its tooltip says so. */
    public static <T extends UIElement> T mark(T button, Runnable pressed) {
        MARKED.put(button, pressed);
        button.style(style -> style.tooltips(Component.translatable("folkways.inspector.enter")
            .withStyle(ChatFormatting.GRAY)));
        return button;
    }

    /** Presses the first marked button under {@code root} that is shown and active; false when there is none. */
    public static boolean press(UIElement root) {
        if (root == null) {
            return false;
        }
        Deque<UIElement> open = new ArrayDeque<>();
        open.add(root);
        while (!open.isEmpty()) {
            UIElement at = open.poll();
            if (!at.isDisplayed()) {
                continue;
            }
            Runnable pressed = MARKED.get(at);
            if (pressed != null && at.isActive()) {
                pressed.run();
                return true;
            }
            open.addAll(at.getChildren());
        }
        return false;
    }
}

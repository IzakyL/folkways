package io.github.izakyl.folkways.core.front.client;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class IconTooltips {

    private static final Map<UIElement, Component> LABELS = new WeakHashMap<>();

    private IconTooltips() {
    }

    public static void install(UIElement element, Component label) {
        element.style(style -> style.tooltips());
        LABELS.put(element, label);
    }

    static void render(Screen screen, GuiGraphics graphics) {
        ModularUI ui = ModularUI.of(screen);
        if (ui == null) {
            return;
        }
        for (var entry : LABELS.entrySet()) {
            UIElement element = entry.getKey();
            if (element.getModularUI() != ui || !element.isDisplayed() || !element.isSelfOrChildHover()) {
                continue;
            }
            int x = Math.round(element.getPositionX()) - 12;
            int top = Math.round(element.getPositionY());
            int y = top < screen.height / 2
                ? Math.round(element.getPositionY() + element.getSizeHeight()) + 24 : top - 24;
            graphics.renderTooltip(Minecraft.getInstance().font, entry.getValue(), x, y);
            break;
        }
    }
}

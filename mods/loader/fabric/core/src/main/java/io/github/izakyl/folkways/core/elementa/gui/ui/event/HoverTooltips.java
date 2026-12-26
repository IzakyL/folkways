package io.github.izakyl.folkways.core.elementa.gui.ui.event;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

public final class HoverTooltips {
    public final List<Component> texts = new ArrayList<>();
    public TooltipComponent component;

    public static HoverTooltips empty() {
        return new HoverTooltips();
    }

    public HoverTooltips append(Component... lines) {
        Collections.addAll(texts, lines);
        return this;
    }

    public HoverTooltips tooltipComponent(TooltipComponent value) {
        component = value;
        return this;
    }
}

package io.github.izakyl.folkways.core.base.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;

public interface ClientTooltip extends ClientTooltipComponent {
    int getHeight();

    @Override
    default int getHeight(Font font) {
        return getHeight();
    }
}

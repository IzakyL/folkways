package io.github.izakyl.folkways.core.front.client.ponder;

import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.jetbrains.annotations.Nullable;

final class PromptTooltip {
    private PromptTooltip() {
    }

    static void draw(GuiGraphics graphics, @Nullable Component title, Optional<TooltipComponent> cues, int mouseX,
            int mouseY) {
        // Vanilla places the component after the first line, so a prompt that has no title keeps that line empty.
        graphics.renderTooltip(Minecraft.getInstance().font, List.of(title == null ? Component.empty() : title), cues,
            mouseX, mouseY);
    }
}

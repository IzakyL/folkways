package io.github.izakyl.folkways.core.front.client.ponder;

import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

final class PromptTooltip {
    private PromptTooltip() {
    }

    static void draw(GuiGraphics graphics, @Nullable Component title, Optional<TooltipComponent> cues, int mouseX,
            int mouseY) {
        List<Either<FormattedText, TooltipComponent>> lines = new ArrayList<>();
        if (title != null) {
            lines.add(Either.left(title));
        }
        cues.ifPresent(cue -> lines.add(Either.right(cue)));
        graphics.renderComponentTooltipFromElements(Minecraft.getInstance().font, lines, mouseX, mouseY,
            ItemStack.EMPTY);
    }
}

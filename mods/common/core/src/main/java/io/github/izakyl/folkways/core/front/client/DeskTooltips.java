package io.github.izakyl.folkways.core.front.client;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.mojang.datafixers.util.Either;
import io.github.izakyl.folkways.core.front.api.ui.Cues;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.ui.screen.DeskTextures;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.joml.Matrix4f;

/**
 * Tooltips over the desk stand on its popup plate, their words light and unshadowed and wrapped
 * to a readable width; those of the view from above's chips stand on the same plate. An item's tooltip keeps its own
 * look.
 */
public final class DeskTooltips {

    static final int PLATE = Inks.POPUP;
    private static final int LINE_HEIGHT = 10;
    // Words past this wrap: tooltips here are given as whole sentences, which vanilla would only wrap at the screen.
    private static final int WRAP = 220;

    private DeskTooltips() {
    }

    /** A line of a tooltip's words, as the desk sets them. */
    public record Line(FormattedText text) implements TooltipComponent {
    }

    /** Key hints, as the desk sets them. */
    public record Inked(Cues cues) implements TooltipComponent {
    }

    static ClientTooltipComponent lines(Line line) {
        Font font = Minecraft.getInstance().font;
        List<FormattedCharSequence> split = font.split(line.text(), WRAP);
        return new Lines(split.isEmpty() ? List.of(FormattedCharSequence.EMPTY) : split);
    }

    static void gather(boolean empty, List<Either<FormattedText, TooltipComponent>> elements) {
        if (!empty || !DeskTextures.isDesk(ModularUI.of(Minecraft.getInstance().screen))) {
            return;
        }
        elements.replaceAll(element -> element.map(
            text -> Either.<FormattedText, TooltipComponent>right(new Line(text)),
            image -> Either.<FormattedText, TooltipComponent>right(image instanceof Cues cues ? new Inked(cues) : image)));
    }

    static boolean plate(boolean empty, List<? extends ClientTooltipComponent> components) {
        boolean desk = components.stream()
            .anyMatch(component -> component instanceof Lines || component instanceof CueLines lines && lines.inked());
        // The view from above's own chips and menus keep vanilla's widgets; their tips stand on the same plate.
        boolean above = empty && Minecraft.getInstance().screen instanceof OverheadScreen;
        return desk || above;
    }

    private record Lines(List<FormattedCharSequence> lines) implements ClientTooltipComponent {

        @Override
        public int getHeight() {
            return lines.size() * LINE_HEIGHT;
        }

        @Override
        public int getWidth(Font font) {
            int widest = 0;
            for (FormattedCharSequence line : lines) {
                widest = Math.max(widest, font.width(line));
            }
            return widest;
        }

        @Override
        public void renderText(Font font, int x, int y, Matrix4f matrix, MultiBufferSource.BufferSource buffer) {
            for (int index = 0; index < lines.size(); index++) {
                font.drawInBatch(lines.get(index), x, y + index * LINE_HEIGHT, Rows.INK, false, matrix, buffer,
                    Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            }
        }
    }
}

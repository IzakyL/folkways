package io.github.izakyl.folkways.core.card.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.ui.screen.DeskTextures;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;

/**
 * A card is inked for the ledger's paper. Standing in the world on a dark plate ({@link Window#plate}) each ink is
 * swapped for its light counterpart, so the same card reads on both: the plate's stylesheet inks what has no ink of
 * its own, {@link #plate} what was inked where it was made, and the card's own drawn controls ask {@link #ink}.
 */
public final class CardInk {
    private static final Map<Integer, Integer> LIGHT = Map.ofEntries(
        Map.entry(0xFF3B2A1A, 0xFFDDDDDD),
        Map.entry(0xFF2B1C12, 0xFFFFFFFF),
        Map.entry(0xFF7D6748, 0xFFAAAAAA),
        Map.entry(0xFF8F7F62, 0xFF8A8A8A),
        Map.entry(0xFF9A3324, 0xFFFF8F7A),
        Map.entry(0xFF8A2416, 0xFFFF8F7A),
        Map.entry(0xFF557A46, 0xFF9BDB7F),
        Map.entry(0xFF3D6429, 0xFF9BDB7F),
        Map.entry(0xFFB07A1E, 0xFFF2C45A),
        Map.entry(0xFF7D7466, 0xFFAAAAAA),
        // The game's own dark inks, as a tooltip or a warning set in a component carries them.
        Map.entry(0xFF000000, 0xFFDDDDDD),
        Map.entry(0xFF0000AA, 0xFF8CA8FF),
        Map.entry(0xFF00AA00, 0xFF9BDB7F),
        Map.entry(0xFF00AAAA, 0xFF7FD8D8),
        Map.entry(0xFFAA0000, 0xFFFF8F7A),
        Map.entry(0xFFAA00AA, 0xFFE09BE0),
        Map.entry(0xFF555555, 0xFF9A9A9A));
    /**
     * A section's heading: red ink on paper, gold on the plate, the gold of what is chosen there, so it never reads as
     * a warning.
     */
    public static final int HEADING = 0xFFF0C060;
    /** Words that open something, light blue on the plate. */
    private static final int LINK = 0xFF8CC8FF;
    private static final String LINKS = "folkways_link";

    private CardInk() {
    }

    /** Lightens every word under {@code root} that was inked for paper; what is already light is left. */
    public static void plate(UIElement root) {
        if (root instanceof TextElement text) {
            int color = text.getTextStyle().textColor();
            int light = root.hasClass(Rows.HEADING) ? HEADING : root.hasClass(LINKS) ? LINK : light(color);
            if (light != color) {
                text.textStyle(style -> style.textColor(light));
            }
            // Words inked within the text itself, as a figure's name or a placeholder is, are swapped too.
            Component words = text.getText();
            if (words != null && inked(words)) {
                text.setText(lit(words));
            }
        }
        // A field's placeholder is inked where the field was made, as a quiet word on paper.
        if (root instanceof TextField field) {
            Component placeholder = field.getTextFieldStyle().placeholder();
            if (placeholder != null && inked(placeholder)) {
                field.textFieldStyle(style -> style.placeholder(lit(placeholder)));
                // The field keeps the line it last drew until its text is set again.
                if (field.getText().isEmpty()) {
                    field.setText("", false);
                }
            }
        }
        for (UIElement child : root.getChildren()) {
            plate(child);
        }
    }

    /** The ink a control drawn by the card uses where it stands: as given on paper, its light one on a plate. */
    static int ink(UIElement drawn, int paper) {
        return onPlate(drawn) ? light(paper) : paper;
    }

    static boolean onPlate(UIElement drawn) {
        for (UIElement at = drawn; at != null; at = at.getParent()) {
            if (at.hasClass(Window.PLATE) || at.hasClass(DeskTextures.OVERHEAD)) {
                return true;
            }
        }
        return false;
    }

    private static boolean inked(Component words) {
        TextColor color = words.getStyle().getColor();
        if (color != null && LIGHT.containsKey(0xFF000000 | color.getValue())) {
            return true;
        }
        return words.getSiblings().stream().anyMatch(CardInk::inked);
    }

    private static Component lit(Component words) {
        MutableComponent lit = words.plainCopy();
        TextColor color = words.getStyle().getColor();
        lit.setStyle(color == null ? words.getStyle()
            : words.getStyle().withColor(light(0xFF000000 | color.getValue()) & 0xFFFFFF));
        words.getSiblings().forEach(sibling -> lit.append(lit(sibling)));
        return lit;
    }

    private static int light(int ink) {
        return LIGHT.getOrDefault(ink, ink);
    }
}

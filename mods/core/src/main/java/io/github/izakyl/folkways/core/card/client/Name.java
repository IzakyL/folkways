package io.github.izakyl.folkways.core.card.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * A setting's name before its control, with the hotkey that steps it in a small tab when it has one. On a compact card
 * it keeps to one line, cut short with an ellipsis where its column is narrower, the whole name in its tooltip.
 */
final class Name extends UIElement {
    static final int NAME_ROOM = 120;
    /** How wide a compact card's names run before they are cut short. */
    static final int COMPACT_NAME_ROOM = 60;
    private static final String ELLIPSIS = "…";
    private final ItemStack icon;
    private final Component text;
    private final boolean oneLine;
    private final List<FormattedCharSequence> lines;
    private final String key;
    private final float width;

    Name(ItemStack icon, Component text, @Nullable KeyMapping mapping) {
        this(icon, text, mapping, NAME_ROOM, false);
    }

    Name(ItemStack icon, Component text, @Nullable KeyMapping mapping, int room, boolean oneLine) {
        this.icon = icon;
        this.text = text;
        this.oneLine = oneLine;
        lines = oneLine ? List.of(text.getVisualOrderText()) : Minecraft.getInstance().font.split(text, room);
        String name = mapping == null || mapping.isUnbound() ? "" : mapping.getTranslatedKeyMessage().getString();
        this.key = name.length() <= 2 ? name : name.substring(0, 2);
        width = width(icon, text, key, room);
        layout(layout -> layout.width(width)
            .height(12 + Math.max(0, lines.size() - 1) * 10).flexShrink(0));
        style(style -> style.tooltips(text));
    }

    /** How wide the name is drawn. */
    float width() {
        return width;
    }

    static float width(ItemStack icon, Component text, String key) {
        return width(icon, text, key, NAME_ROOM);
    }

    static float width(ItemStack icon, Component text, String key, int room) {
        var font = Minecraft.getInstance().font;
        return Math.min(room, font.width(text)) + (icon.isEmpty() ? 0 : 14)
            + (key.isEmpty() ? 0 : Math.round(font.width(key) * .75F) + 6);
    }

    private int keyRoom(Font font) {
        return key.isEmpty() ? 0 : Math.round(font.width(key) * .75F) + 6;
    }

    // The name cut to the room it has, an ellipsis where it was cut.
    static FormattedCharSequence fitted(Font font, Component text, int room) {
        if (font.width(text) <= room) {
            return text.getVisualOrderText();
        }
        FormattedText cut = font.substrByWidth(text, Math.max(0, room - font.width(ELLIPSIS)));
        return Language.getInstance().getVisualOrder(FormattedText.composite(cut, FormattedText.of(ELLIPSIS)));
    }

    @Override
    public void drawBackgroundAdditional(GUIContext context) {
        super.drawBackgroundAdditional(context);
        var graphics = context.graphics;
        var font = Minecraft.getInstance().font;
        int x = Math.round(getPositionX()), y = Math.round(getPositionY());
        if (!icon.isEmpty()) {
            graphics.pose().pushPose();
            graphics.pose().translate(x, y, 0);
            graphics.pose().scale(.75F, .75F, 1);
            graphics.renderItem(icon, 0, 0);
            graphics.pose().popPose();
            x += 14;
        }
        int textWidth = 0;
        List<FormattedCharSequence> shown = oneLine ? List.of(fitted(font, text, Math.round(getSizeWidth()) - (x
            - Math.round(getPositionX())) - keyRoom(font))) : lines;
        for (int line = 0; line < shown.size(); line++) {
            FormattedCharSequence words = shown.get(line);
            graphics.drawString(font, words, x, y + 2 + line * 10, Rows.INK, false);
            textWidth = Math.max(textWidth, font.width(words));
        }
        if (!key.isEmpty()) {
            float scale = .75F;
            graphics.pose().pushPose();
            graphics.pose().translate(x + textWidth + 4, y + 3, 200);
            graphics.pose().scale(scale, scale, 1);
            graphics.fill(-1, -1, font.width(key), 8, Inks.KEY_TAB);
            graphics.drawString(font, key, 0, 0, Inks.TEXT, false);
            graphics.pose().popPose();
        }
    }
}

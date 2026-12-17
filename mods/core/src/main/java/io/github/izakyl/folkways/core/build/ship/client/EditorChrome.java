package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;

/**
 * What the two editors keep in the same places: a thin bar along the top (leave, the parts tray, undo, fit, the
 * layers, the name and save), a dot on it that tells whether a drawing is under way or went wrong, the outcome of
 * what was done as a toast at the bottom right, and the keys on a card that {@code ?} shows.
 */
final class EditorChrome {

    static final String KEY = "folkways.editor.";
    static final float BAR = 20f;
    private static final int BAR_INK = 0xE00B1013;
    private static final int RULE = 0x40F2C45A;
    private static final long TOAST_MS = 4500;
    private static final long TROUBLE_MS = 9000;

    /** How a toast is coloured. */
    enum Tone { INFO, GOOD, BAD }

    /** A line of the key card: the keys, then what they do. */
    record Shortcut(String keys, Component does) {
    }

    private record Toast(UIElement plate, long until) {
    }

    final UIElement root;
    private final String own;
    private final EditorLayers layers;
    private final UIElement bar = new UIElement();
    private final UIElement lead = Rows.strip();
    private final UIElement trail = Rows.strip();
    private final Label summary = new Label();
    private final UIElement dot = new UIElement();
    private final UIElement layerMenu = new UIElement();
    private final UIElement toasts = new UIElement();
    private final UIElement help = new UIElement();
    private final List<Toast> shown = new ArrayList<>();
    private final Button layerButton;
    private boolean busy;
    private boolean trouble;
    private Component lastSaid = Component.empty();

    /**
     * @param own the editor's own token prefix, for the ids its tests and takes press ({@code folkways.design} or
     *            {@code folkways.ship_editor})
     */
    EditorChrome(String own, Component title, EditorLayers layers) {
        this.own = own;
        this.layers = layers;
        root = new UIElement().layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0).top(0)
            .widthPercent(100).heightPercent(100));
        root.setAllowHitTest(false);

        bar.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0).right(0).top(0).height(BAR)
            .flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).paddingHorizontal(4).gapAll(6));
        bar.style(style -> style.background(new ColorRectTexture(BAR_INK)));
        Tokens.name(bar, KEY + "bar");
        UIElement rule = new UIElement().layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0)
            .right(0).bottom(0).height(1));
        rule.style(style -> style.background(new ColorRectTexture(RULE)));
        rule.setAllowHitTest(false);

        lead.layout(layout -> layout.gapAll(2).flexShrink(0).widthAuto());
        trail.layout(layout -> layout.gapAll(2).flexShrink(0).widthAuto());
        UIElement middle = Rows.strip().layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0)
            .justifyContent(dev.vfyjxf.taffy.style.AlignContent.CENTER).gapAll(6));
        // The editor's name keeps its width; a long summary beside it is what gives way, cut off inside the strip
        // rather than written over the name and the buttons at the right end.
        middle.setOverflowVisible(false);
        Label named = Rows.value(title.copy().withStyle(ChatFormatting.BOLD));
        named.layout(layout -> layout.flexShrink(0));
        named.textStyle(style -> style.textColor(0xFF000000 | ShipLook.PICKED));
        Tokens.name(named, KEY + "title");
        dot.layout(layout -> layout.width(5).height(5).flexShrink(0));
        Tokens.name(dot, KEY + "progress");
        summary.layout(layout -> layout.flexShrink(1).minWidth(0).widthAuto());
        summary.textStyle(style -> style.textWrap(TextWrap.HIDE).textColor(Inks.QUIET).adaptiveWidth(true));
        Tokens.name(summary, own + ".status");
        middle.addChildren(named, dot, summary);
        bar.addChildren(lead, middle, trail, rule);

        layerButton = small(Component.translatable(KEY + "layers"), this::toggleLayers);
        Tokens.name(layerButton, KEY + "layers");
        layerMenu.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).top(BAR + 2).width(150)
            .flexDirection(FlexDirection.COLUMN).paddingAll(3).gapAll(1));
        layerMenu.style(style -> style.background(new ColorRectTexture(Inks.POPUP)).zIndex(Window.aboveWindows() + 50));
        layerMenu.setDisplay(false);
        Tokens.name(layerMenu, KEY + "layers.menu");
        layers.listen(this::fillLayers);
        fillLayers();

        toasts.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).right(8).bottom(8).width(220)
            .flexDirection(FlexDirection.COLUMN).alignItems(AlignItems.FLEX_END).gapAll(3));
        toasts.setAllowHitTest(false);

        help.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0).right(0).top(0).bottom(0)
            .alignItems(AlignItems.CENTER).justifyContent(dev.vfyjxf.taffy.style.AlignContent.CENTER));
        help.setDisplay(false);
        help.setAllowHitTest(false);
        Tokens.name(help, KEY + "help");

        root.addChildren(bar, layerMenu, toasts, help);
        root.addEventListener(UIEvents.TICK, event -> tick());
    }

    // ------------------------------------------------------------------------------------------------ the bar

    static Button small(Component label, Runnable pressed) {
        Button button = new Button().setText(label);
        button.layout(layout -> layout.height(15).paddingHorizontal(5).paddingVertical(0).flexShrink(0));
        button.setOnClick(event -> pressed.run());
        return button;
    }

    /** A button at the left end of the bar, under the editor's own id. */
    Button lead(String key, Component label, Runnable pressed) {
        Button button = small(label, pressed);
        Tokens.name(button, own + "." + key);
        lead.addChildren(button);
        return button;
    }

    /** The layers menu's button, after whatever lead buttons came before it. */
    void layersButton() {
        lead.addChildren(layerButton);
    }

    void gap() {
        UIElement line = new UIElement().layout(layout -> layout.width(1).height(11).flexShrink(0).marginHorizontal(2));
        line.style(style -> style.background(new ColorRectTexture(0x30FFFFFF)));
        lead.addChildren(line);
    }

    /** Something at the right end of the bar, before the help button. */
    void trail(UIElement element) {
        trail.addChildren(element);
    }

    TextField name(String placeholder) {
        TextField name = new TextField();
        name.layout(layout -> layout.width(96).height(14).flexShrink(0));
        name.textFieldStyle(style -> style.placeholder(Rows.placeholder(Component.translatable(placeholder))));
        Tokens.name(name, own + ".name");
        trail.addChildren(name);
        return name;
    }

    Button trail(String key, Component label, Runnable pressed) {
        Button button = small(label, pressed);
        Tokens.name(button, own + "." + key);
        trail.addChildren(button);
        return button;
    }

    void helpButton() {
        Button question = small(Component.literal("?"), this::toggleHelp);
        Tokens.name(question, KEY + "help.toggle");
        question.style(style -> style.tooltips(Component.translatable(KEY + "help")));
        trail.addChildren(question);
    }

    /** What the drawing comes to, beside the title. */
    void summary(Component text) {
        summary.setText(text);
    }

    Component summary() {
        return summary.getText();
    }

    /** Whether a drawing is under way; the dot pulses while it is. */
    void busy(boolean drawing) {
        busy = drawing;
        if (drawing) {
            trouble = false;
        }
    }

    // ---------------------------------------------------------------------------------------------- layers

    private void toggleLayers() {
        boolean open = !layerMenu.isDisplayed();
        layerMenu.setDisplay(open);
        if (open) {
            float x = layerButton.getPositionX();
            layerMenu.layout(layout -> layout.left(x));
        }
    }

    void closeLayers() {
        layerMenu.setDisplay(false);
    }

    private void fillLayers() {
        layerMenu.clearAllChildren();
        for (EditorLayers.Layer layer : layers.offered()) {
            boolean on = layers.on(layer);
            Button row = new Button().noText();
            row.addClass("folkways_nav");
            row.layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100).height(15)
                .alignItems(AlignItems.CENTER).gapAll(5).paddingHorizontal(3));
            UIElement box = new UIElement().layout(layout -> layout.width(7).height(7).flexShrink(0));
            int ink = on ? 0xFF000000 | swatch(layer) : 0x00000000;
            box.style(style -> style.background(new ColorRectTexture(ink)));
            UIElement frame = new UIElement().layout(layout -> layout.width(9).height(9).flexShrink(0).paddingAll(1)
                .alignItems(AlignItems.CENTER).justifyContent(dev.vfyjxf.taffy.style.AlignContent.CENTER));
            frame.style(style -> style.background(new ColorRectTexture(0xFF000000 | swatch(layer) & 0x7F7F7F)));
            frame.addChildren(box);
            Label name = Rows.name(Component.translatable(KEY + "layer." + layer.key));
            name.textStyle(style -> style.textColor(on ? Inks.TEXT : Inks.QUIET));
            Label keys = Rows.value(Component.literal(layer == EditorLayers.Layer.WIRING ? "X" : ""));
            keys.textStyle(style -> style.textColor(Inks.PALE));
            row.addChildren(frame, name, keys);
            row.setOnClick(event -> layers.toggle(layer));
            row.style(style -> style.tooltips(Component.translatable(KEY + "layer." + layer.key + ".tip")));
            // The wiring layer keeps the id the wiring button had.
            Tokens.name(row, layer == EditorLayers.Layer.WIRING ? "folkways.design.wiring" : KEY + "layer." + layer.key);
            layerMenu.addChildren(row);
        }
        layerButton.setText(Component.translatable(KEY + "layers.count",
            layers.offered().stream().filter(layers::on).count()));
    }

    private static int swatch(EditorLayers.Layer layer) {
        return switch (layer) {
            case WIRING -> ShipLook.typeColor("shaft");
            case PORTS -> ShipLook.typeColor("walk");
            case REFUSED -> ShipLook.CLASH;
            case BALANCE -> ShipLook.BALANCE;
            case EXCLUDED -> 0x9AA3A8;
        };
    }

    // ---------------------------------------------------------------------------------------------- toasts

    /** Says how something went, at the bottom right, for a few seconds; trouble stays longer and marks the dot. */
    void toast(Component text, Tone tone) {
        lastSaid = text;
        if (tone == Tone.BAD) {
            trouble = true;
        }
        float wide = Math.min(220, net.minecraft.client.Minecraft.getInstance().font.width(text) + 16);
        UIElement plate = Rows.strip().layout(layout -> layout.heightAuto().minHeight(16).width(wide)
            .paddingRight(6).gapAll(5).alignItems(AlignItems.STRETCH));
        plate.style(style -> style.background(new ColorRectTexture(0xE60B1013)));
        int ink = switch (tone) {
            case INFO -> 0xFF8CC8FF;
            case GOOD -> 0xFF9BDB7F;
            case BAD -> 0xFFFF6F5E;
        };
        UIElement marker = new UIElement().layout(layout -> layout.width(2).flexShrink(0));
        marker.style(style -> style.background(new ColorRectTexture(ink)));
        Label words = Rows.text(text);
        words.layout(layout -> layout.flexGrow(1).flexShrink(1).minWidth(0).paddingVertical(3));
        words.textStyle(style -> style.textColor(tone == Tone.BAD ? 0xFFFFC9BF : Inks.TEXT));
        for (Toast older : shown) {
            older.plate().getChildren().stream().filter(Label.class::isInstance)
                .forEach(label -> Tokens.name(label, KEY + "toast.old"));
        }
        Tokens.name(words, KEY + "toast");
        plate.addChildren(marker, words);
        shown.add(new Toast(plate, Util.getMillis() + (tone == Tone.BAD ? TROUBLE_MS : TOAST_MS)));
        toasts.addChildren(plate);
        while (shown.size() > 3) {
            toasts.removeChild(shown.removeFirst().plate());
        }
    }

    /** Clears the dot's trouble, once what went wrong is put right. */
    void settled() {
        trouble = false;
    }

    private void tick() {
        long now = Util.getMillis();
        shown.removeIf(toast -> {
            if (toast.until() < now) {
                toasts.removeChild(toast.plate());
                return true;
            }
            return false;
        });
        int ink;
        if (busy) {
            double wave = 0.5 + 0.5 * Math.sin(now / 140.0);
            ink = ((int) (90 + 165 * wave) << 24) | (Inks.BUSY & 0xFFFFFF);
        } else if (trouble) {
            ink = 0xFFFF6F5E;
        } else {
            ink = 0xFF5FA36B;
        }
        dot.style(style -> style.background(new ColorRectTexture(ink)).tooltips(busy
            ? Component.translatable(KEY + "drawing") : lastSaid));
    }

    // ------------------------------------------------------------------------------------------------ help

    void shortcuts(List<Shortcut> lines) {
        help.clearAllChildren();
        UIElement card = new UIElement().layout(layout -> layout.width(250).flexDirection(FlexDirection.COLUMN)
            .paddingAll(8).gapAll(2));
        card.style(style -> style.background(new ColorRectTexture(0xF00B1013)));
        card.addChildren(EditorRail.title(Component.translatable(KEY + "help")));
        for (Shortcut line : lines) {
            UIElement row = Rows.strip().layout(layout -> layout.height(12).gapAll(8));
            Label keys = Rows.value(Component.literal(line.keys()));
            keys.layout(layout -> layout.width(78).flexShrink(0));
            keys.textStyle(style -> style.textColor(0xFF000000 | ShipLook.PICKED));
            Label does = Rows.name(line.does());
            does.textStyle(style -> style.textColor(Inks.TEXT));
            row.addChildren(keys, does);
            card.addChildren(row);
        }
        Label close = Rows.note(Component.translatable(KEY + "help.close"));
        close.layout(layout -> layout.marginTop(4));
        card.addChildren(close);
        help.addChildren(card);
    }

    void toggleHelp() {
        help.setDisplay(!help.isDisplayed());
    }

    boolean helpShown() {
        return help.isDisplayed();
    }

    void hideHelp() {
        help.setDisplay(false);
    }
}

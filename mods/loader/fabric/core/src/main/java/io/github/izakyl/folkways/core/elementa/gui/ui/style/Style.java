package io.github.izakyl.folkways.core.elementa.gui.ui.style;

import dev.vfyjxf.taffy.style.LengthPercentage;
import dev.vfyjxf.taffy.style.LengthPercentageAuto;
import dev.vfyjxf.taffy.style.TaffyDimension;
import dev.vfyjxf.taffy.style.TaffyStyle;
import io.github.izakyl.folkways.core.elementa.gui.texture.IGuiTexture;
import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;

public final class Style {
    private final UIElement element;
    private final List<Stylesheet> local = new ArrayList<>();
    private final Map<String, StyleValue<?>> values = new HashMap<>();
    private List<Component> tooltips = List.of();
    private IGuiTexture background;
    private IGuiTexture overlay;
    private int zIndex;
    private boolean overflowVisible = true;
    private float opacity = 1;

    public Style(UIElement element) {
        this.element = element;
    }

    public void add(Stylesheet sheet) {
        local.add(sheet);
    }

    public List<Stylesheet> resolve(List<Stylesheet> inherited) {
        List<Stylesheet> sheets = inherited;
        if (!local.isEmpty()) {
            sheets = new ArrayList<>(inherited);
            sheets.addAll(local);
        }
        values.clear();
        for (Stylesheet sheet : sheets) {
            for (StyleRule rule : sheet.rules()) {
                if (rule.matcher().matches(element)) {
                    values.putAll(rule.properties());
                }
            }
        }
        return sheets;
    }

    private Object value(String name, Object fallback) {
        var property = values.get(name);
        return property == null ? fallback : property.get();
    }

    private float number(String name, float fallback) {
        return (float) value(name, fallback);
    }

    private LengthPercentage padding(String name, LengthPercentage inset) {
        if (!inset.equals(LengthPercentage.ZERO)) {
            return inset;
        }
        return LengthPercentage.length(number(name, number("padding-all", 0)));
    }

    public void applyDefaults(TaffyStyle box) {
        if (values.isEmpty()) {
            return;
        }
        if (box.size.height.isAuto() && values.containsKey("height")) {
            box.size.height = TaffyDimension.length(number("height", 0));
        }
        if (box.size.width.isAuto() && values.containsKey("width")) {
            box.size.width = TaffyDimension.length(number("width", 0));
        }
        if (box.minSize.height.isAuto() && values.containsKey("min-height")) {
            box.minSize.height = TaffyDimension.length(number("min-height", 0));
        }
        if (box.gap.width.equals(LengthPercentage.ZERO) && values.containsKey("gap-all")) {
            box.gap.width = box.gap.height = LengthPercentage.length(number("gap-all", 0));
        }
        if (box.margin.left.equals(LengthPercentageAuto.ZERO) && values.containsKey("margin-left")) {
            box.margin.left = LengthPercentageAuto.length(number("margin-left", 0));
        }
        box.padding.left = padding("padding-left", box.padding.left);
        box.padding.right = padding("padding-right", box.padding.right);
        box.padding.top = padding("padding-top", box.padding.top);
        box.padding.bottom = padding("padding-bottom", box.padding.bottom);
    }

    public int textColor() {
        return (int) value("text-color", 0xfff0eee6);
    }

    public boolean textShadow() {
        return (boolean) value("text-shadow", false);
    }

    public Style background(IGuiTexture value) {
        background = value;
        return this;
    }

    public IGuiTexture background() {
        return background(false, false);
    }

    public IGuiTexture background(boolean hovered, boolean pressed) {
        if (background != null) {
            return background;
        }
        Object base = value("base-background", value("background", null));
        return (IGuiTexture) (pressed ? value("pressed-background", base)
            : hovered ? value("hover-background", base) : base);
    }

    /** A texture only one kind of control has, by its stylesheet name. */
    public IGuiTexture texture(String name) {
        return (IGuiTexture) value(name, null);
    }

    public Style overlay(IGuiTexture value) {
        overlay = value;
        return this;
    }

    public IGuiTexture overlay() {
        return overlay;
    }

    public Style zIndex(int value) {
        zIndex = value;
        return this;
    }

    public int zIndex() {
        return zIndex;
    }

    public Style tooltips(Component... lines) {
        return tooltips(List.of(lines));
    }

    public Style tooltips(List<? extends Component> lines) {
        tooltips = List.copyOf(lines);
        return this;
    }

    public List<Component> getTooltips() {
        return tooltips;
    }

    public boolean overflowVisible() {
        return overflowVisible;
    }

    public Style overflowVisible(boolean value) {
        overflowVisible = value;
        return this;
    }

    public float opacity() {
        return opacity;
    }

    public Style opacity(float value) {
        opacity = value;
        return this;
    }
}

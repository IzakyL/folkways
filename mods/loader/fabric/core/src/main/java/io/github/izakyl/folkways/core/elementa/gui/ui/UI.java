package io.github.izakyl.folkways.core.elementa.gui.ui;

import io.github.izakyl.folkways.core.elementa.gui.ui.style.Stylesheet;
import java.util.List;
import java.util.function.UnaryOperator;

public record UI(UIElement root) {

    public UIElement getRootElement() {
        return root;
    }

    public static UI of(UIElement root, List<Stylesheet> sheets) {
        sheets.forEach(root::addLocalStylesheet);
        return new UI(root);
    }

    public static UI of(UIElement root, List<Stylesheet> sheets, UnaryOperator<UI> configure) {
        return configure.apply(of(root, sheets));
    }
}

package io.github.izakyl.folkways.core.elementa.gui.ui.style;

import io.github.izakyl.folkways.core.elementa.gui.ui.UIElement;
import java.util.Arrays;
import java.util.List;

/** Desk sheets use type and class selectors with the descendant combinator. */
public final class HierarchicalStyleMatcher {
    private final List<String[]> selectors;

    private HierarchicalStyleMatcher(String selector) {
        selectors = Arrays.stream(selector.trim().replace(":host", "").split("\\s+"))
            .map(part -> part.split("\\.")).toList();
    }

    public static HierarchicalStyleMatcher parse(String selector) {
        return new HierarchicalStyleMatcher(selector);
    }

    boolean matches(UIElement element) {
        int last = selectors.size() - 1;
        if (!matches(element, selectors.get(last))) {
            return false;
        }
        for (int i = last - 1; i >= 0; i--) {
            do {
                element = element.getParent();
                if (element == null) {
                    return false;
                }
            } while (!matches(element, selectors.get(i)));
        }
        return true;
    }

    private static boolean matches(UIElement element, String[] parts) {
        if (!parts[0].isEmpty() && !parts[0].equals(element.getType())) {
            return false;
        }
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].equals("__disabled__") ? element.isActive() : !element.hasClass(parts[i])) {
                return false;
            }
        }
        return true;
    }
}

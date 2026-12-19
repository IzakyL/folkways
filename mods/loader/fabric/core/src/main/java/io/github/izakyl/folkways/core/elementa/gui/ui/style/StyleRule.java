package io.github.izakyl.folkways.core.elementa.gui.ui.style;

import java.util.Map;

public record StyleRule(HierarchicalStyleMatcher matcher, Map<String, StyleValue<?>> properties) {
}

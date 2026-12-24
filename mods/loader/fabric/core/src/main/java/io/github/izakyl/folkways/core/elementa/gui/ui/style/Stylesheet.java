package io.github.izakyl.folkways.core.elementa.gui.ui.style;

import io.github.izakyl.folkways.core.elementa.gui.texture.ColorRectTexture;
import io.github.izakyl.folkways.core.elementa.gui.texture.SpriteTexture;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public record Stylesheet(List<StyleRule> rules) {
    private static final Pattern RULE = Pattern.compile("([^{}]+)\\{([^{}]*)}");

    static Stylesheet parse(String source) {
        List<StyleRule> rules = new ArrayList<>();
        var matcher = RULE.matcher(source.replaceAll("//[^\\n]*", ""));
        while (matcher.find()) {
            Map<String, StyleValue<?>> properties = new HashMap<>();
            for (String declaration : matcher.group(2).split(";")) {
                String[] pair = declaration.split(":", 2);
                if (pair.length == 2) {
                    String key = pair[0].trim();
                    Object value = parseValue(key, pair[1].trim());
                    if (value != null) {
                        properties.put(key, StyleValue.constant(value));
                    }
                }
            }
            for (String selector : matcher.group(1).split(",")) {
                rules.add(new StyleRule(HierarchicalStyleMatcher.parse(selector), properties));
            }
        }
        return new Stylesheet(rules);
    }

    private static Object parseValue(String key, String value) {
        return switch (key) {
            case "text-color", "error-color", "cursor-color" -> color(value);
            case "text-shadow" -> Boolean.parseBoolean(value);
            case "background", "base-background", "hover-background", "pressed-background", "focus-overlay",
                "mark-background", "unmark-background" -> {
                if (value.startsWith("sprite(")) {
                    yield SpriteTexture.of(value.substring(7, value.length() - 1));
                }
                // The flat Elementa theme uses the fill colour of an SDF plate.
                int hash = value.indexOf('#');
                int end = value.contains(",") ? value.indexOf(',') : value.length() - 1;
                yield new ColorRectTexture(hash < 0 ? 0 : color(value.substring(hash, end)));
            }
            case "height", "width", "min-height", "gap-all", "padding-all", "padding-left",
                "padding-right", "padding-top", "padding-bottom", "margin-left" ->
                value.equals("auto") ? null : Float.valueOf(value);
            default -> null;
        };
    }

    private static int color(String hex) {
        int value = Integer.parseUnsignedInt(hex.substring(1), 16);
        return hex.length() == 7 ? 0xff000000 | value : value;
    }
}

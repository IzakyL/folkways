package io.github.izakyl.folkways.core.base.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public final class KeyCategories {
    public static final KeyMapping.Category GENERAL = category("general");
    public static final KeyMapping.Category OVERHEAD = category("overhead");
    public static final KeyMapping.Category COMMAND = category("rts");

    private KeyCategories() {
    }

    private static KeyMapping.Category category(String path) {
        return KeyMapping.Category.register(Identifier.fromNamespaceAndPath("folkways_core", path));
    }
}

package io.github.izakyl.folkways.core.base;

import net.minecraft.resources.Identifier;

public final class PlatformIds {
    private PlatformIds() {
    }

    public static Identifier of(String namespace, String path) {
        return Identifier.fromNamespaceAndPath(namespace, path);
    }

    public static Identifier parse(String id) {
        return Identifier.parse(id);
    }

    public static Identifier vanilla(String path) {
        return Identifier.withDefaultNamespace(path);
    }
}

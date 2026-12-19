package io.github.izakyl.folkways.core.base;

import net.minecraft.resources.ResourceLocation;

public final class PlatformIds {
    private PlatformIds() {
    }

    public static ResourceLocation of(String namespace, String path) {
        return new ResourceLocation(namespace, path);
    }

    public static ResourceLocation parse(String id) {
        return new ResourceLocation(id);
    }

    public static ResourceLocation vanilla(String path) {
        return new ResourceLocation("minecraft", path);
    }
}

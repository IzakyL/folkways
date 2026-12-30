package io.github.izakyl.folkways.core.front.api.ui;

import io.github.izakyl.folkways.core.base.PlatformIds;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

public final class GlyphReload implements ClientModInitializer, SimpleSynchronousResourceReloadListener {
    @Override
    public void onInitializeClient() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(this);
    }

    @Override
    public ResourceLocation getFabricId() {
        return PlatformIds.of("folkways_core", "glyphs");
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        UiGlyphs.clearSizes();
    }
}

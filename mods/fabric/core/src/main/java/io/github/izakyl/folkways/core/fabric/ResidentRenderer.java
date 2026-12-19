package io.github.izakyl.folkways.core.fabric;

import io.github.izakyl.folkways.core.base.PlatformIds;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;

public final class ResidentRenderer implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        BookSync.registerClient();
        EntityRendererRegistry.register(FolkwaysFabric.RESIDENT, context ->
            new MobRenderer<Resident, PlayerModel<Resident>>(context,
                new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F) {
                {
                    addLayer(new ItemInHandLayer<>(this, context.getItemInHandRenderer()));
                }

                @Override
                public ResourceLocation getTextureLocation(Resident resident) {
                    return PlatformIds.vanilla("textures/entity/player/wide/steve.png");
                }
            });
    }
}

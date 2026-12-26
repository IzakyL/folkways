package io.github.izakyl.folkways.vanilla.person;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;

final class ResidentArmorRendering {
    private ResidentArmorRendering() {
    }

    static <S extends HumanoidRenderState, M extends HumanoidModel<S>>
            HumanoidArmorLayer<S, M, HumanoidModel<S>> layer(RenderLayerParent<S, M> parent,
            EntityRendererProvider.Context context, boolean slim) {
        var layers = slim ? ModelLayers.PLAYER_SLIM_ARMOR : ModelLayers.PLAYER_ARMOR;
        var armor = ArmorModelSet.bake(layers, context.getModelSet(), HumanoidModel<S>::new);
        return new HumanoidArmorLayer<>(parent, armor, context.getEquipmentRenderer());
    }
}

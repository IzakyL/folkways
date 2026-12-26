package io.github.izakyl.folkways.vanilla.person;

import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.base.PerBoneRender;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.GeoRenderLayer;
import io.github.izakyl.folkways.core.equipment.api.WornGearLayers;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoBackend.Crew;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoParts.Part;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoRenderer.State;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;

final class ResidentGeoGearLayer extends GeoRenderLayer<Crew, ResidentEntity, State> {
    private final HumanoidModel<HumanoidRenderState> standIn;
    private final List<RenderLayer<HumanoidRenderState, HumanoidModel<HumanoidRenderState>>> layers;

    ResidentGeoGearLayer(ResidentGeoBackend backend, EntityRendererProvider.Context context) {
        super(backend);
        standIn = new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER));
        layers = WornGearLayers.of(this::model, context);
    }

    HumanoidModel<HumanoidRenderState> model() {
        return standIn;
    }

    @Override
    public void addPerBoneRender(RenderPassInfo<State> pass, BiConsumer<GeoBone, PerBoneRender<State>> tasks) {
        if (layers.isEmpty()) return;
        for (var bone : pass.model().boneLookup().get().values()) {
            if (Part.of(bone.name()) != Part.BODY) continue;
            tasks.accept(bone, (info, body, collector) -> {
                if (ResidentGeoArmorLayer.hidden(body)
                        || !ResidentGeoArmorLayer.anchor(info.poseStack(), body, Part.BODY)) return;
                State state = info.renderState();
                standIn.setupAnim(state);
                standIn.body.resetPose();
                for (var layer : layers) {
                    layer.submit(info.poseStack(), collector, info.packedLight(), state, state.yRot, state.xRot);
                }
            });
            return;
        }
    }
}

package io.github.izakyl.folkways.vanilla.person;

import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.GeoRenderLayer;
import com.geckolib.util.RenderUtil;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoBackend.Crew;
import io.github.izakyl.folkways.vanilla.person.ResidentGeoRenderer.State;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;

final class ResidentGeoHeldItemLayer extends GeoRenderLayer<Crew, ResidentEntity, State> {
    private final CastLineRenderer castLine;

    ResidentGeoHeldItemLayer(ResidentGeoBackend backend, EntityRendererProvider.Context context, CastLineRenderer castLine) {
        super(backend);
        this.castLine = castLine;
    }

    @Override
    public void addRenderData(Crew crew, ResidentEntity resident, State state, float partialTick) {
        state.dish = CarriedDish.extract(resident);
        state.weapon = ResidentWeaponPoses.of(resident).isPresent();
        state.casting = CastLineRenderer.casting(resident, resident.getMainHandItem());
    }

    @Override
    public void submitRenderTask(RenderPassInfo<State> pass, SubmitNodeCollector collector) {
        var state = pass.renderState();
        if (!pass.willRender() || state.dish == null && state.getMainHandItemState().isEmpty()) return;
        pass.renderPosed(() -> {
            var grip = new ResidentGrip<>(pass.model().boneLookup().get().values(), GeoBone::name,
                ResidentGeoArmorLayer::hidden, state.weapon);
            if (grip.hand == null) return;
            var pose = pass.poseStack();
            pose.pushPose();
            try {
                pose.last().set(pass.getModelRenderMatrixPose());
                if (state.dish != null) {
                    if (grip.otherHand == null) return;
                    var right = palm(pose, grip.hand, grip.gripOffset);
                    var left = palm(pose, grip.otherHand, grip.otherGripOffset);
                    pose.last().pose().setTranslation(right.add(left).mul(0.5F));
                    state.dish.submit(pose, collector, pass.packedLight(), state.outlineColor);
                } else {
                    RenderUtil.transformToBone(pose, grip.hand);
                    pose.translate(0, -grip.gripOffset / 16F, 0);
                    pose.scale(-1, -1, 1);
                    pose.mulPose(Axis.XP.rotationDegrees(-90));
                    pose.mulPose(Axis.YP.rotationDegrees(180));
                    var item = state.getMainHandItemState();
                    if (state.casting) castLine.rodTip(item, pose);
                    item.submit(pose, collector, pass.packedLight(), OverlayTexture.NO_OVERLAY, state.outlineColor);
                }
            } finally {
                pose.popPose();
            }
        });
    }

    private static Vector3f palm(PoseStack pose, GeoBone bone, float offset) {
        pose.pushPose();
        RenderUtil.transformToBone(pose, bone);
        var palm = pose.last().pose().transformPosition(new Vector3f(0, (-offset - 2) / 16F, 0));
        pose.popPose();
        return palm;
    }
}

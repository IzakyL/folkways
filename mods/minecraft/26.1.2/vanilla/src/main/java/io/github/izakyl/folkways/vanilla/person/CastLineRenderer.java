package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.vanilla.person.mixin.cast.RodLayers;
import io.github.izakyl.folkways.vanilla.person.mixin.cast.RodTransform;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class CastLineRenderer {
    private static final RenderType FLOAT_TYPE =
        RenderTypes.entityCutout(PlatformIds.vanilla("textures/entity/fishing_hook.png"));

    private Matrix4f rootInverse;
    private Vec3 tip;

    static boolean casting(ResidentEntity resident, ItemStack stack) {
        return CastLineGeometry.casting(resident, stack);
    }

    static Vec3 waterOffset(ResidentEntity resident, float partialTick, Vec3 renderOffset) {
        BlockPos cell = resident.castLine().orElse(null);
        if (cell == null || !resident.level().getFluidState(cell).is(FluidTags.WATER)) {
            return null;
        }
        Vec3 body = resident.getPosition(partialTick).add(renderOffset);
        return CastLineGeometry.floatPosition(resident, cell, partialTick).subtract(body);
    }

    void begin(Vec3 water, PoseStack pose) {
        tip = null;
        rootInverse = water == null ? null : new Matrix4f(pose.last().pose()).invert();
    }

    void rodTip(ItemStackRenderState rod, PoseStack pose) {
        if (rootInverse == null || rod.isEmpty()) {
            return;
        }
        pose.pushPose();
        var first = ((RodLayers) rod).folkways$layers()[0];
        ((RodTransform) first).folkways$applyTransform(pose.last());
        // The display transform includes the half-block translation to the sprite's origin.
        Vector3f point = pose.last().pose().transformPosition(new Vector3f(14.5F / 16F, 14.5F / 16F, 0.5F));
        rootInverse.transformPosition(point);
        tip = new Vec3(point.x, point.y, point.z);
        pose.popPose();
    }

    void submit(Vec3 water, PoseStack pose, SubmitNodeCollector collector, int light, CameraRenderState camera) {
        if (water == null || tip == null) {
            return;
        }
        pose.pushPose();
        pose.translate(water.x, water.y, water.z);
        pose.pushPose();
        pose.scale(0.5F, 0.5F, 0.5F);
        pose.mulPose(camera.orientation);
        collector.submitCustomGeometry(pose, FLOAT_TYPE, (quad, floats) -> {
            CastVertices.corner(floats, quad, light, 0.0F, 0, 0, 1);
            CastVertices.corner(floats, quad, light, 1.0F, 0, 1, 1);
            CastVertices.corner(floats, quad, light, 1.0F, 1, 1, 0);
            CastVertices.corner(floats, quad, light, 0.0F, 1, 0, 0);
        });
        pose.popPose();

        // Capture the strand now. The same renderer may have submitted another rod by draw time.
        Vec3 delta = tip.subtract(water.add(0, 0.25D, 0));
        collector.submitCustomGeometry(pose, RenderTypes.lines(), (frame, line) ->
            CastLineGeometry.emit(delta, (at, normal) -> point(line, frame, at, normal)));
        pose.popPose();
    }

    private static void point(VertexConsumer line, PoseStack.Pose pose, Vector3f at, Vector3f normal) {
        line.addVertex(pose, at.x, at.y, at.z).setColor(0xFF202020)
            .setNormal(pose, normal.x, normal.y, normal.z).setLineWidth(1);
    }
}

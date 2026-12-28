package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.core.base.PlatformIds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class CastLineRenderer {

    private static final ResourceLocation FLOAT_TEXTURE =
        PlatformIds.vanilla("textures/entity/fishing_hook.png");
    private static final RenderType FLOAT_TYPE = RenderType.entityCutout(FLOAT_TEXTURE);

    private Matrix4f rootInverse;
    private Vec3 tip;

    static boolean casting(ResidentEntity resident, ItemStack stack) {
        return CastLineGeometry.casting(resident, stack);
    }

    void begin(ResidentEntity resident, PoseStack pose) {
        tip = null;
        rootInverse = resident.castLine().isPresent() ? new Matrix4f(pose.last().pose()).invert() : null;
    }

    // Called with the very same hand/bone matrix used to draw the rod, before its item display transform.
    void rodTip(ResidentEntity resident, ItemStack stack, ItemDisplayContext display, boolean left, PoseStack pose) {
        if (rootInverse == null || !casting(resident, stack)) {
            return;
        }
        pose.pushPose();
        var model = Minecraft.getInstance().getItemRenderer().getModel(stack, resident.level(), resident,
            resident.getId() + display.ordinal());
        model.getTransforms().getTransform(display).apply(left, pose);
        // The vanilla cast rod's tip is the centre of pixel (14, 1) in the 16x16 sprite.
        Vector3f point = pose.last().pose().transformPosition(new Vector3f(6.5F / 16F, 6.5F / 16F, 0));
        rootInverse.transformPosition(point);
        tip = new Vec3(point.x, point.y, point.z);
        pose.popPose();
    }

    void render(ResidentEntity resident, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, EntityRenderDispatcher dispatcher, Vec3 renderOffset) {
        BlockPos cell = resident.castLine().orElse(null);
        if (cell == null || tip == null || !resident.level().getFluidState(cell).is(FluidTags.WATER)) {
            return;
        }
        Vec3 body = resident.getPosition(partialTick).add(renderOffset);
        Vec3 water = CastLineGeometry.floatPosition(resident, cell, partialTick);

        pose.pushPose();
        pose.translate(water.x - body.x, water.y - body.y, water.z - body.z);

        pose.pushPose();
        pose.scale(0.5F, 0.5F, 0.5F);
        pose.mulPose(dispatcher.cameraOrientation());
        PoseStack.Pose quad = pose.last();
        VertexConsumer floats = buffers.getBuffer(FLOAT_TYPE);
        CastVertices.corner(floats, quad, light, 0.0F, 0, 0, 1);
        CastVertices.corner(floats, quad, light, 1.0F, 0, 1, 1);
        CastVertices.corner(floats, quad, light, 1.0F, 1, 1, 0);
        CastVertices.corner(floats, quad, light, 0.0F, 1, 0, 0);
        pose.popPose();

        Vec3 from = water.subtract(body).add(0, 0.25D, 0);
        Vec3 delta = tip.subtract(from);
        VertexConsumer line = buffers.getBuffer(RenderType.lines());
        CastLineGeometry.emit(delta, (point, normal) -> CastVertices.point(line, pose.last(), point, normal));
        pose.popPose();
    }
}

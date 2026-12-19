package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.common.ToolActions;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@OnlyIn(Dist.CLIENT)
final class CastLineRenderer {

    private static final ResourceLocation FLOAT_TEXTURE =
        new ResourceLocation("textures/entity/fishing_hook.png");
    private static final RenderType FLOAT_TYPE = RenderType.entityCutout(FLOAT_TEXTURE);

    private static final double FLOAT_DEPTH = 0.15D;
    private static final double BOB_AMPLITUDE = 0.03D;
    private static final double BOB_PERIOD = 40.0D;

    private static final int SEGMENTS = 16;

    private Matrix4f rootInverse;
    private Vec3 tip;

    static void install(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ResourceLocation cast = new ResourceLocation("cast");
            var original = ItemProperties.getProperty(Items.FISHING_ROD, cast);
            ItemProperties.register(Items.FISHING_ROD, cast, (stack, level, owner, seed) ->
                owner instanceof ResidentEntity resident && stack == resident.getMainHandItem()
                    && resident.castLine().isPresent() ? 1.0F : original.call(stack, level, owner, seed));
        });
    }

    static boolean casting(ResidentEntity resident, ItemStack stack) {
        return resident.castLine().isPresent() && stack == resident.getMainHandItem()
            && stack.canPerformAction(ToolActions.FISHING_ROD_CAST);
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
        Vec3 water = floatPosition(resident, cell, partialTick);

        pose.pushPose();
        pose.translate(water.x - body.x, water.y - body.y, water.z - body.z);

        pose.pushPose();
        pose.scale(0.5F, 0.5F, 0.5F);
        pose.mulPose(dispatcher.cameraOrientation());
        PoseStack.Pose quad = pose.last();
        VertexConsumer floats = buffers.getBuffer(FLOAT_TYPE);
        corner(floats, quad, light, 0.0F, 0, 0, 1);
        corner(floats, quad, light, 1.0F, 0, 1, 1);
        corner(floats, quad, light, 1.0F, 1, 1, 0);
        corner(floats, quad, light, 0.0F, 1, 0, 0);
        pose.popPose();

        Vec3 from = water.subtract(body).add(0, 0.25D, 0);
        Vec3 delta = tip.subtract(from);
        // A thin, slack strand, with both ends fixed even when the rod is below the float.
        double sag = Math.min(0.25D, delta.horizontalDistance() * 0.10D);
        // Separate segments, not a strip: a buffer that batches every resident's line together would otherwise join
        // one fisher's rod tip to the next one's float with a stray line.
        VertexConsumer line = buffers.getBuffer(RenderType.lines());
        Vector3f start = strand(delta, sag, 0);
        for (int i = 1; i <= SEGMENTS; i++) {
            Vector3f end = strand(delta, sag, (double) i / SEGMENTS);
            Vector3f normal = new Vector3f(end).sub(start).normalize();
            line.vertex(pose.last().pose(), start.x, start.y, start.z).color(0xFF202020)
                .normal(pose.last().normal(), normal.x, normal.y, normal.z).endVertex();
            line.vertex(pose.last().pose(), end.x, end.y, end.z).color(0xFF202020)
                .normal(pose.last().normal(), normal.x, normal.y, normal.z).endVertex();
            start = end;
        }
        pose.popPose();
    }

    private static Vector3f strand(Vec3 delta, double sag, double t) {
        return new Vector3f((float) (delta.x * t), (float) (0.25D + delta.y * t - 4.0D * sag * t * (1.0D - t)),
            (float) (delta.z * t));
    }

    private static Vec3 floatPosition(ResidentEntity resident, BlockPos cell, float partialTick) {
        double phase = (resident.level().getGameTime() + partialTick) / BOB_PERIOD * Math.PI * 2.0D;
        double surface = resident.level().getFluidState(cell).getHeight(resident.level(), cell);
        return new Vec3(
            cell.getX() + 0.5D,
            cell.getY() + surface - FLOAT_DEPTH + Math.sin(phase) * BOB_AMPLITUDE,
            cell.getZ() + 0.5D);
    }

    private static void corner(VertexConsumer buffer, PoseStack.Pose pose, int light, float x, int y,
            int u, int v) {
        buffer.vertex(pose.pose(), x - 0.5F, y - 0.5F, 0.0F)
            .color(-1)
            .uv(u, v)
            .overlayCoords(OverlayTexture.NO_OVERLAY)
            .uv2(light)
            .normal(pose.normal(), 0.0F, 1.0F, 0.0F).endVertex();
    }
}

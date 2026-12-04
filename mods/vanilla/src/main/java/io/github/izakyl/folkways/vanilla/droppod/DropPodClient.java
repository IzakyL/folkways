package io.github.izakyl.folkways.vanilla.droppod;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

final class DropPodClient {
    private DropPodClient() {
    }

    static void install(IEventBus bus) {
        bus.addListener(DropPodClient::renderers);
    }

    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(DropPodContent.LAUNCHER_ENTITY.get(), context -> new LauncherRenderer());
        event.registerEntityRenderer(DropPodContent.POD_ENTITY.get(), PodRenderer::new);
    }

    private static void draw(PoseStack pose, MultiBufferSource buffers, int light, int overlay, PodBlock.Kind kind) {
        Minecraft.getInstance().getItemRenderer().renderStatic(DropPodContent.stack(kind, ""),
            ItemDisplayContext.NONE, light, overlay, pose, buffers, null, 0);
    }

    private static final class LauncherRenderer implements BlockEntityRenderer<LauncherBlockEntity> {
        @Override
        public void render(LauncherBlockEntity launcher, float partial, PoseStack pose, MultiBufferSource buffers,
                           int light, int overlay) {
            if (!launcher.loaded()) return;
            pose.pushPose();
            pose.translate(.5, .5, .5);
            pose.mulPose(Axis.YP.rotationDegrees(-launcher.getBlockState().getValue(DropPodLauncher.FACING).toYRot()));
            // The loaded pod already has a block model.
            pose.popPose();
        }
    }

    private static final class PodRenderer extends EntityRenderer<DropPodEntity> {
        PodRenderer(EntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        public void render(DropPodEntity pod, float yaw, float partial, PoseStack pose, MultiBufferSource buffers,
                           int light) {
            if (!pod.docked()) {
                pose.pushPose();
                pose.translate(.5, .5, .5);
                draw(pose, buffers, light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, pod.kind());
                pose.popPose();
            }
            super.render(pod, yaw, partial, pose, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(DropPodEntity entity) {
            return ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "textures/entity/" + entity.kind().id + ".png");
        }
    }
}

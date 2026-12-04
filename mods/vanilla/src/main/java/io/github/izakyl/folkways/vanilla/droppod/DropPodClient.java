package io.github.izakyl.folkways.vanilla.droppod;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

final class DropPodClient {
    private DropPodClient() {
    }

    static void install(IEventBus bus) {
        bus.addListener(DropPodClient::renderers);
        bus.addListener(DropPodClient::models);
    }

    private static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "block/" + name));
    }

    private static void models(ModelEvent.RegisterAdditional event) {
        event.register(model("drop_pod_launcher_leaf"));
        for (PodBlock.Kind kind : PodBlock.Kind.values()) {
            if (DropPodContent.stack(kind, "").isEmpty()) continue;
            event.register(model(kind.id));
            if (kind != PodBlock.Kind.BOMBARD) event.register(model(kind.id + "_hatch"));
        }
    }

    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(DropPodContent.LAUNCHER_ENTITY.get(), context -> new LauncherRenderer());
        event.registerEntityRenderer(DropPodContent.POD_ENTITY.get(), PodRenderer::new);
    }

    private static void draw(String name, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var minecraft = Minecraft.getInstance();
        var baked = minecraft.getModelManager().getModel(model(name));
        // A development checkout without the optional artwork can still render and play.
        if (baked == minecraft.getModelManager().getMissingModel()) return;
        minecraft.getBlockRenderer().getModelRenderer().renderModel(pose.last(),
            buffers.getBuffer(Sheets.cutoutBlockSheet()), null, baked, 1, 1, 1, light, overlay);
    }

    private static void rotateX(PoseStack pose, double x, double y, double z, float degrees) {
        pose.translate(x, y, z);
        pose.mulPose(Axis.XP.rotationDegrees(degrees));
        pose.translate(-x, -y, -z);
    }

    private static final class LauncherRenderer implements BlockEntityRenderer<LauncherBlockEntity> {
        @Override
        public void render(LauncherBlockEntity launcher, float partial, PoseStack pose, MultiBufferSource buffers,
                           int light, int overlay) {
            pose.pushPose();
            pose.translate(.5, 0, .5);
            pose.mulPose(Axis.YP.rotationDegrees(-launcher.getBlockState().getValue(DropPodLauncher.FACING).toYRot()));
            for (int leaf = 0; leaf < 2; leaf++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(leaf * 180));
                pose.translate(-.375, 1, 0);
                pose.mulPose(Axis.ZP.rotationDegrees(-90 * launcher.openness(partial)));
                pose.translate(.375, -1, 0);
                pose.translate(-.5, 0, -.5);
                draw("drop_pod_launcher_leaf", pose, buffers, light, overlay);
                pose.popPose();
            }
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
                pose.mulPose(Axis.YP.rotationDegrees(-pod.facing().toYRot()));
                pose.translate(-.5, 0, -.5);
                draw(pod.kind().id, pose, buffers, light, OverlayTexture.NO_OVERLAY);
                if (pod.kind() != PodBlock.Kind.BOMBARD) {
                    rotateX(pose, .5, .25, .1875, -90 * pod.hatchProgress(partial));
                    draw(pod.kind().id + "_hatch", pose, buffers, light, OverlayTexture.NO_OVERLAY);
                }
                pose.popPose();
            }
            super.render(pod, yaw, partial, pose, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(DropPodEntity entity) {
            return TextureAtlas.LOCATION_BLOCKS;
        }
    }
}

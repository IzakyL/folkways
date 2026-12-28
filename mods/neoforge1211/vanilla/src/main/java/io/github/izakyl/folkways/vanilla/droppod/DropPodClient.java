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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.event.AddPackFindersEvent;

final class DropPodClient {
    private DropPodClient() {
    }

    static void install(IEventBus bus) {
        bus.addListener(DropPodClient::renderers);
        bus.addListener(DropPodClient::models);
        bus.addListener(DropPodClient::addPackFinder);
    }

    private static void addPackFinder(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES || !ModList.get().isLoaded("createliberate")) return;
        event.addPackFinders(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "resourcepacks/droppod_liberate"),
            PackType.CLIENT_RESOURCES, Component.translatable("folkways.drop_pod.liberate_pack"),
            PackSource.BUILT_IN, true, Pack.Position.TOP);
    }

    private static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "block/" + name));
    }

    private static void models(ModelEvent.RegisterAdditional event) {
        event.register(model("drop_pod_launcher_leaf"));
        event.register(model("supply_pod_landed"));
        event.register(model("crew_pod_walls"));
        event.register(model("crew_pod_roof"));
        event.register(model("crew_pod_lift"));
        for (PodBlock.Kind kind : PodBlock.Kind.values()) {
            if (DropPodContent.stack(kind, "").isEmpty()) continue;
            event.register(model(kind.id));
        }
    }

    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(DropPodContent.POD_BLOCK_ENTITY.get(), context -> new PlacedPodRenderer());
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

    private static final class PlacedPodRenderer implements BlockEntityRenderer<PodBlockEntity> {
        @Override
        public void render(PodBlockEntity pod, float partial, PoseStack pose, MultiBufferSource buffers,
                           int light, int overlay) {
            var state = pod.getBlockState();
            if (!PodBlock.lower(state)) return;
            pose.pushPose();
            pose.translate(.5, 0, .5);
            pose.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(BlockStateProperties.HORIZONTAL_FACING).toYRot()));
            pose.translate(-.5, 0, -.5);
            PodLabel.draw(((PodBlock) state.getBlock()).kind(), pod.cargo(), pose, buffers, light, overlay);
            pose.popPose();
        }

        @Override
        public AABB getRenderBoundingBox(PodBlockEntity pod) {
            return new AABB(pod.getBlockPos()).expandTowards(0, 1, 0);
        }
    }

    private static final class LauncherRenderer implements BlockEntityRenderer<LauncherBlockEntity> {
        @Override
        public void render(LauncherBlockEntity launcher, float partial, PoseStack pose, MultiBufferSource buffers,
                           int light, int overlay) {
            var stored = launcher.contained();
            if (stored != null && PodBlock.lower(stored.state())) {
                pose.pushPose();
                pose.translate(.5, 0, .5);
                pose.mulPose(Axis.YP.rotationDegrees(180 - stored.state().getValue(
                    BlockStateProperties.HORIZONTAL_FACING).toYRot()));
                pose.translate(-.5, 0, -.5);
                var kind = ((PodBlock) stored.state().getBlock()).kind();
                draw(kind.id, pose, buffers, light, overlay);
                PodLabel.draw(kind, stored.nbt() == null ? "" : stored.nbt().getString("cargo"),
                    pose, buffers, light, overlay);
                pose.popPose();
            }
            if (!DropPodLauncher.lower(launcher.getBlockState())) return;
            pose.pushPose();
            pose.translate(.5, 0, .5);
            pose.mulPose(Axis.YP.rotationDegrees(180 - launcher.getBlockState().getValue(DropPodLauncher.FACING).toYRot()));
            for (int leaf = 0; leaf < 2; leaf++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(leaf * 180));
                pose.translate(-11 / 16d, -3 / 16d, 0);
                pose.mulPose(Axis.ZP.rotationDegrees(-90 * launcher.openness(partial)));
                pose.translate(11 / 16d, 3 / 16d, 0);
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
                pose.mulPose(Axis.YP.rotationDegrees(180 - pod.facing().toYRot()));
                pose.translate(-.5, 0, -.5);
                if (pod.landed() && pod.kind() == PodBlock.Kind.CREW) {
                    deploy(pod, partial, pose, buffers, light);
                } else if (pod.landed() && pod.kind() == PodBlock.Kind.SUPPLY) {
                    // Change to the open store while the doors are still underground.
                    pose.translate(0, pod.liftOffset(partial), 0);
                    draw(pod.supplyOpen() ? "supply_pod_landed" : pod.kind().id,
                        pose, buffers, light, OverlayTexture.NO_OVERLAY);
                } else {
                    draw(pod.kind().id, pose, buffers, light, OverlayTexture.NO_OVERLAY);
                    PodLabel.draw(pod.kind(), pod.cargo(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
                }
                pose.popPose();
            }
            super.render(pod, yaw, partial, pose, buffers, light);
        }

        private void deploy(DropPodEntity pod, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            pose.pushPose();
            pose.translate(0, pod.liftOffset(partial), 0);
            draw("crew_pod_lift", pose, buffers, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();

            pose.translate(0, pod.shellOffset(partial), 0);
            draw("crew_pod_walls", pose, buffers, light, OverlayTexture.NO_OVERLAY);
            float slide = 10 / 16f * pod.roofOpening(partial);
            for (int side = -1; side <= 1; side += 2) {
                pose.pushPose();
                pose.translate(.25 + side * (5 / 16d + slide), 0, 0);
                pose.scale(.5f, 1, 1);
                draw("crew_pod_roof", pose, buffers, light, OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
        }

        @Override
        public ResourceLocation getTextureLocation(DropPodEntity entity) {
            return TextureAtlas.LOCATION_BLOCKS;
        }
    }
}

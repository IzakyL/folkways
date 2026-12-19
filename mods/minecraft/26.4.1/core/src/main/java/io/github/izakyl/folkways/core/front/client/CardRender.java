package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

final class CardRender {
    private CardRender() {
    }

    static void inFront(PoseStack pose, Vec3 anchor, Runnable draw) {
        var centre = pose.last().pose().transformPosition(anchor.toVector3f());
        OverlayBuffers.current().camera.viewRotationMatrix.transformPosition(centre);
        float depth = -centre.z();
        pose.pushPose();
        try {
            if (depth > 0.15f) {
                float scale = 0.15f / depth;
                pose.last().pose().scaleLocal(scale, scale, scale);
            }
            draw.run();
        } finally {
            pose.popPose();
        }
    }

    static void drawItem(PoseStack pose, OverlayBuffers buffers, ItemStack stack) {
        var client = Minecraft.getInstance();
        var item = new ItemStackRenderState();
        client.getItemModelResolver().updateForTopItem(item, stack, ItemDisplayContext.GUI, client.level, null, 0);
        item.submit(pose, OverlayBuffers.current().collector, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
    }
}

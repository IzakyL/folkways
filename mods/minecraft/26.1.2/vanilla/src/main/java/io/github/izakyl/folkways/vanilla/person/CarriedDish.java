package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.RenderShape;

record CarriedDish(BlockModelRenderState plate, ItemStackRenderState item) {
    static CarriedDish extract(ResidentEntity resident) {
        var dish = resident.getMainHandItem();
        if (resident.workMotion() != ResidentMotion.SERVING || dish.isEmpty()) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (dish.getItem() instanceof BlockItem block) {
            var state = block.getBlock().defaultBlockState();
            if (state.getRenderShape() == RenderShape.MODEL) {
                var plate = new BlockModelRenderState();
                minecraft.getBlockModelResolver().update(plate, state, BlockDisplayContext.create());
                return new CarriedDish(plate, null);
            }
        }
        var item = new ItemStackRenderState();
        minecraft.getItemModelResolver().updateForLiving(item, dish, ItemDisplayContext.FIXED, resident);
        return new CarriedDish(null, item);
    }

    void submit(PoseStack pose, SubmitNodeCollector collector, int light, int outline) {
        pose.pushPose();
        pose.translate(0, 0.04F, 0);
        pose.scale(0.55F, 0.55F, 0.55F);
        if (plate != null) {
            pose.translate(-0.5F, 0, -0.5F);
            plate.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, outline);
        } else {
            pose.translate(0, 0.03F, 0);
            pose.mulPose(Axis.XP.rotationDegrees(90));
            item.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, outline);
        }
        pose.popPose();
    }
}

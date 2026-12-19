package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * A served dish held out in front with both hands. A dish that is a block, such as a plated meal, shows the model
 * it has when set on a table; any other item shows its own model, lying flat.
 */
@OnlyIn(Dist.CLIENT)
final class CarriedDish {
    // How large the dish shows against the body, and how far it sits above the palms, in blocks.
    private static final float SIZE = 0.55F;
    private static final float RAISE = 0.04F;

    private CarriedDish() {
    }

    static boolean carried(ResidentEntity resident) {
        return resident.workMotion() == ResidentMotion.SERVING && !resident.getMainHandItem().isEmpty();
    }

    /** Draws the dish resting on the current origin, in a frame with y up and z toward the bearer's front. */
    static void render(ResidentEntity resident, ItemStack dish, PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft minecraft = Minecraft.getInstance();
        pose.pushPose();
        pose.translate(0, RAISE, 0);
        pose.scale(SIZE, SIZE, SIZE);
        BlockState plated = dish.getItem() instanceof BlockItem block ? block.getBlock().defaultBlockState() : null;
        if (plated != null && plated.getRenderShape() == RenderShape.MODEL) {
            pose.translate(-0.5F, 0, -0.5F);
            minecraft.getBlockRenderer().renderSingleBlock(plated, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        } else {
            pose.translate(0, 0.03F, 0);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(90));
            minecraft.getItemRenderer().renderStatic(resident, dish, ItemDisplayContext.FIXED, false, pose, buffers,
                resident.level(), light, OverlayTexture.NO_OVERLAY, resident.getId());
        }
        pose.popPose();
    }
}

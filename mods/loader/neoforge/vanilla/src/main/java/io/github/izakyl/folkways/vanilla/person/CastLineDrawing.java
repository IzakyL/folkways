package io.github.izakyl.folkways.vanilla.person;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.core.base.PlatformIds;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.ItemAbilities;
import org.joml.Vector3f;

final class CastLineDrawing {
    private CastLineDrawing() {
    }

    static void install(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ResourceLocation cast = PlatformIds.vanilla("cast");
            var original = ItemProperties.getProperty(new ItemStack(Items.FISHING_ROD), cast);
            ItemProperties.register(Items.FISHING_ROD, cast, (stack, level, owner, seed) ->
                owner instanceof ResidentEntity resident && stack == resident.getMainHandItem()
                    && resident.castLine().isPresent() ? 1.0F : original.call(stack, level, owner, seed));
        });
    }

    static boolean canCast(ItemStack stack) {
        return stack.canPerformAction(ItemAbilities.FISHING_ROD_CAST);
    }

    static void point(VertexConsumer line, PoseStack.Pose pose, Vector3f at, Vector3f normal) {
        line.addVertex(pose, at.x, at.y, at.z).setColor(0xFF202020)
            .setNormal(pose, normal.x, normal.y, normal.z);
    }

    static void corner(VertexConsumer buffer, PoseStack.Pose pose, int light, float x, int y,
            int u, int v) {
        buffer.addVertex(pose, x - 0.5F, y - 0.5F, 0.0F)
            .setColor(-1)
            .setUv(u, v)
            .setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light)
            .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }
}

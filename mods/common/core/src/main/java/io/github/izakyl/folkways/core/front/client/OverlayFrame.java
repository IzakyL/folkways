package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.Vec3;

public record OverlayFrame(PoseStack poseStack, Vec3 camera, float partialTick) {
}

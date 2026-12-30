package io.github.izakyl.folkways.vanilla.create.rail.domain;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.GlobalRailwayManager;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.front.client.ColonyTools;
import io.github.izakyl.folkways.core.front.client.OverlayFrame;
import io.github.izakyl.folkways.core.front.client.ShadowPass;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class RailHighlight {

    private static final int REQUEST_INTERVAL_TICKS = 20;
    private static final double RANGE = 96.0D;
    private static final float RED = 0.95F;
    private static final float GREEN = 0.75F;
    private static final float BLUE = 0.25F;

    private static UUID activeColonyId;
    private static int requestCooldown;

    private RailHighlight() {
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            reset();
            return;
        }
        Optional<UUID> colony = ColonyTools.colony(minecraft.player);
        if (colony.isEmpty()) {
            reset();
            return;
        }
        if (!colony.get().equals(activeColonyId)) {
            activeColonyId = colony.get();
            RailPackets.forget();
            requestCooldown = 0;
        }
        if (requestCooldown <= 0 && minecraft.getConnection() != null) {
            requestCooldown = REQUEST_INTERVAL_TICKS;
            Packets.sendToServer(new RequestRosterPacket(colony.get()));
        } else {
            requestCooldown--;
        }
    }

    public static void render(OverlayFrame frame) {
        if (ShadowPass.active()) {
            return;
        }
        List<UUID> recognized = RailPackets.recognized();
        Minecraft minecraft = Minecraft.getInstance();
        if (recognized.isEmpty() || minecraft.level == null || minecraft.player == null
            || ColonyTools.colony(minecraft.player).isEmpty()) {
            return;
        }

        GlobalRailwayManager railways = Create.RAILWAYS.sided(minecraft.level);
        float partialTick = frame.partialTick();
        Vec3 camera = frame.camera();
        PoseStack poseStack = frame.poseStack();
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        for (UUID id : recognized) {
            Train train = railways.trains.get(id);
            if (train == null) {
                continue;
            }
            for (Carriage carriage : train.carriages) {
                frameDriverSeats(carriage, camera, partialTick, poseStack, lines);
            }
        }
        buffers.endBatch(RenderType.lines());
        poseStack.popPose();
        buffers.endBatch();
    }

    private static void frameDriverSeats(Carriage carriage, Vec3 camera, float partialTick,
            PoseStack poseStack, VertexConsumer lines) {
        CarriageContraptionEntity entity = carriage.anyAvailableEntity();
        if (entity == null || !(entity.getContraption() instanceof CarriageContraption contraption)) {
            return;
        }
        for (BlockPos local : contraption.conductorSeats.keySet()) {
            Vec3 seat = entity.toGlobalVector(VecHelper.getCenterOf(local), partialTick);
            if (seat.distanceToSqr(camera) > RANGE * RANGE) {
                continue;
            }
            LevelRenderer.renderLineBox(poseStack, lines, AABB.ofSize(seat, 1.0D, 1.0D, 1.0D).inflate(0.02D),
                RED, GREEN, BLUE, 1.0F);
        }
    }

    private static void reset() {
        activeColonyId = null;
        requestCooldown = 0;
        RailPackets.forget();
    }
}

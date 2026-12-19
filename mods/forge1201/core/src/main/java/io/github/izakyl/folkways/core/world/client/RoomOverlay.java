package io.github.izakyl.folkways.core.world.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.izakyl.folkways.core.front.client.Overhead;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ScreenEvent;

/**
 * The colony's rooms while the Rooms lens is shown: each room's floor laid over the top of what stands above it, so a
 * roof shows the plan of the rooms under it, tinted by grade from red (not a room) to blue (splendid), with a line
 * round it, a white mark on its door and over its middle what it is for and its grade. The room under the pointer is lit up and its card's
 * words follow the pointer; a click opens the card.
 */
final class RoomOverlay {
    /** The grade's tint, by tier: not a room, modest, decent, fine, splendid. */
    private static final int[] GRADES = {0xE0563F, 0xEE9A3A, 0xE6D45A, 0x7CC86A, 0x4FB8E0};
    private static final float FILL = 0.38F;
    private static final float FILL_HOVERED = 0.5F;
    private static final double LIFT = 0.03D;
    private static final double LABEL_RANGE = 96.0D;
    private static final int LABEL_BED = 0x90000000;

    private static Optional<ClientRooms.Shown> hovered = Optional.empty();

    private RoomOverlay() {
    }

    static int color(int tier) {
        return GRADES[net.minecraft.util.Mth.clamp(tier, 0, GRADES.length - 1)];
    }

    private static float[] rgb(int color) {
        return new float[]{((color >> 16) & 255) / 255.0F, ((color >> 8) & 255) / 255.0F, (color & 255) / 255.0F};
    }

    /** Lifted toward white, so a thin line of it still reads on any roof and at night. */
    private static float[] edge(int color) {
        float[] rgb = rgb(color);
        return new float[]{0.4F + rgb[0] * 0.6F, 0.4F + rgb[1] * 0.6F, 0.4F + rgb[2] * 0.6F};
    }

    static Optional<ClientRooms.Shown> hovered() {
        return hovered;
    }

    /** What the pointer is over in the view from above, if a room. */
    private static Optional<ClientRooms.Shown> pointed(Minecraft minecraft) {
        Level level = minecraft.level;
        var window = minecraft.getWindow();
        if (level == null || window.getScreenWidth() <= 0 || window.getScreenHeight() <= 0) {
            return Optional.empty();
        }
        double x = minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth();
        double y = minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight();
        return Overhead.screenRay(x, y).flatMap(ray -> {
            BlockHitResult hit = level.clip(new ClipContext(ray.origin(), ray.origin().add(ray.direction().scale(256)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, minecraft.player));
            return hit.getType() == HitResult.Type.BLOCK ? ClientRooms.at(hit.getBlockPos()) : Optional.empty();
        });
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        List<ClientRooms.Shown> rooms = ClientRooms.shown();
        hovered = rooms.isEmpty() ? Optional.empty() : pointed(minecraft);
        if (rooms.isEmpty() || minecraft.level == null) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer fills = buffers.getBuffer(RenderType.debugFilledBox());
        for (ClientRooms.Shown room : rooms) {
            boolean lit = hovered.filter(room::equals).isPresent();
            float[] tint = rgb(color(room.room().tier()));
            for (var cell : room.tops().entrySet()) {
                BlockPos at = BlockPos.of(cell.getKey());
                double top = cell.getValue() + LIFT;
                LevelRenderer.addChainedFilledBoxVertices(pose, fills, at.getX(), top, at.getZ(),
                    at.getX() + 1, top + 0.01, at.getZ() + 1, tint[0], tint[1], tint[2], lit ? FILL_HOVERED : FILL);
            }
            room.room().door().ifPresent(door -> {
                double top = ClientRooms.top(minecraft.level, door) + LIFT + 0.01;
                LevelRenderer.addChainedFilledBoxVertices(pose, fills, door.getX() + 0.25, top, door.getZ() + 0.25,
                    door.getX() + 0.75, top + 0.01, door.getZ() + 0.75, 1.0F, 1.0F, 1.0F, 0.9F);
            });
        }
        buffers.endBatch(RenderType.debugFilledBox());

        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        for (ClientRooms.Shown room : rooms) {
            boolean lit = hovered.filter(room::equals).isPresent();
            float[] rgb = lit ? new float[]{1.0F, 1.0F, 1.0F} : edge(color(room.room().tier()));
            for (var cell : room.tops().entrySet()) {
                BlockPos at = BlockPos.of(cell.getKey());
                double y = cell.getValue() + LIFT + 0.02;
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (room.cells().contains(at.relative(side).asLong())) {
                        continue;
                    }
                    double ax = at.getX() + (side == Direction.EAST ? 1 : 0);
                    double az = at.getZ() + (side == Direction.SOUTH ? 1 : 0);
                    double bx = side.getAxis() == Direction.Axis.Z ? ax + 1 : ax;
                    double bz = side.getAxis() == Direction.Axis.X ? az + 1 : az;
                    segment(pose, lines, new Vec3(ax, y, az), new Vec3(bx, y, bz), rgb, lit ? 1.0F : 0.85F);
                }
            }
        }
        buffers.endBatch(RenderType.lines());

        Font font = minecraft.font;
        for (ClientRooms.Shown room : rooms) {
            label(pose, buffers, font, camera, room);
        }
        buffers.endBatch();
        pose.popPose();
    }

    /** What the room is for and its grade over its middle, facing the camera, grown with distance so it stays legible from above. */
    private static void label(PoseStack pose, MultiBufferSource buffers, Font font, Vec3 camera, ClientRooms.Shown room) {
        Vec3 at = room.labelPoint();
        double distance = at.distanceTo(camera);
        if (distance > LABEL_RANGE) {
            return;
        }
        float scale = (float) net.minecraft.util.Mth.clamp(distance * 0.0022, 0.02, 0.09);
        Minecraft minecraft = Minecraft.getInstance();
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(minecraft.gameRenderer.getMainCamera().rotation());
        pose.scale(scale, -scale, scale);
        // What the room is for, and under it its grade in the grade's own tint.
        line(pose, buffers, font, room.room().use().getVisualOrderText(), -font.lineHeight, 0xFFFFFFFF);
        float[] tint = edge(color(room.room().tier()));
        line(pose, buffers, font, room.room().grade().getVisualOrderText(), 1, 0xFF000000
            | Math.round(tint[0] * 255) << 16 | Math.round(tint[1] * 255) << 8 | Math.round(tint[2] * 255));
        pose.popPose();
    }

    private static void line(PoseStack pose, MultiBufferSource buffers, Font font, FormattedCharSequence text, float top,
            int color) {
        // As a name tag is drawn: a faint pass with its bed seen through what is in front, then the words over it.
        float left = -font.width(text) / 2.0F;
        font.drawInBatch(text, left, top, 0x40000000 | color & 0xFFFFFF, false, pose.last().pose(), buffers,
            Font.DisplayMode.SEE_THROUGH, LABEL_BED, LightTexture.FULL_BRIGHT);
        font.drawInBatch(text, left, top, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL,
            0, LightTexture.FULL_BRIGHT);
    }

    private static void segment(PoseStack pose, VertexConsumer lines, Vec3 from, Vec3 to, float[] rgb, float alpha) {
        float dx = (float) (to.x - from.x);
        float dy = (float) (to.y - from.y);
        float dz = (float) (to.z - from.z);
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        PoseStack.Pose last = pose.last();
        lines.vertex(last.pose(), (float) from.x, (float) from.y, (float) from.z).color(rgb[0], rgb[1], rgb[2], alpha)
            .normal(last.normal(), dx / length, dy / length, dz / length).endVertex();
        lines.vertex(last.pose(), (float) to.x, (float) to.y, (float) to.z).color(rgb[0], rgb[1], rgb[2], alpha)
            .normal(last.normal(), dx / length, dy / length, dz / length).endVertex();
    }

    /** The hovered room's card words beside the pointer, unless its card is open already. */
    static void tooltip(ScreenEvent.Render.Post event) {
        if (!Overhead.activeScreen() || hovered.isEmpty()
                || RoomCard.open().filter(hovered.get().room().anchor()::equals).isPresent()) {
            return;
        }
        var room = hovered.get().room();
        Font font = Minecraft.getInstance().font;
        List<FormattedCharSequence> lines = new java.util.ArrayList<>();
        lines.add(room.title().getVisualOrderText());
        lines.addAll(font.split(room.scores(), 220));
        lines.addAll(font.split(room.advice(), 220));
        event.getGuiGraphics().renderTooltip(font, lines, event.getMouseX(), event.getMouseY());
    }
}

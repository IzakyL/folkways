package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.joml.Quaternionf;

/** A path's ground tint, shared by the draft (including its fainter last stretch) and the posted work. */
final class PathRibbon {
    private final Level level;
    private final PoseStack pose;
    private final VertexConsumer fills;
    private final float[] rgb;
    private final float partialTick;
    private final Predicate<BlockPos> visible;
    private final Set<BlockPos> laid = new HashSet<>();

    PathRibbon(Level level, PoseStack pose, VertexConsumer fills, float[] rgb, float partialTick,
            Predicate<BlockPos> visible) {
        this.level = level;
        this.pose = pose;
        this.fills = fills;
        this.rgb = rgb;
        this.partialTick = partialTick;
        this.visible = visible;
    }

    void draw(List<BlockPos> points, float alpha) {
        if (points.size() == 1) {
            cell(points.getFirst(), alpha);
        }
        for (int at = 1; at < points.size(); at++) {
            BlockPos from = points.get(at - 1);
            BlockPos to = points.get(at);
            // The storage coordinates of different ships can be millions of blocks apart.
            if (!Placed.together(level, from, to)) {
                cell(from, alpha);
                cell(to, alpha);
                continue;
            }
            stretch(from, to, alpha);
        }
    }

    private void cell(BlockPos cell, float alpha) {
        if (laid.add(cell) && visible.test(cell)) {
            Placed.at(level, cell, partialTick).enter(pose);
            pose.translate(.5, 0, .5);
            box(-.5, .5, ColonyHighlightState.floorOf(level, cell) - cell.getY(), alpha);
            pose.popPose();
        }
    }

    private void stretch(BlockPos from, BlockPos to, float alpha) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        double length = Math.hypot(dx, dz);
        boolean straight = Overhead.on() && length > 0;
        if (straight) {
            Placed.at(level, from, partialTick).enter(pose);
            pose.translate(.5, 0, .5);
            pose.mulPose(new Quaternionf().rotationY((float) Math.atan2(-dz, dx)));
        }
        // From above the samples tell us only the floor and visibility. Each uninterrupted run lies
        // on the exact bearing of the path, with its ends halfway between neighbouring samples.
        int steps = Math.max(1, from.distManhattan(to));
        double start = -.5;
        double floor = Double.NaN;
        for (int step = 0; step <= steps; step++) {
            double t = step / (double) steps;
            BlockPos sample = BlockPos.containing(Mth.lerp(t, from.getX(), to.getX()) + .5,
                Mth.lerp(t, from.getY(), to.getY()) + .5, Mth.lerp(t, from.getZ(), to.getZ()) + .5);
            if (!straight) {
                cell(sample, alpha);
                continue;
            }
            double next = visible.test(sample) ? ColonyHighlightState.floorOf(level, sample) - from.getY() : Double.NaN;
            if (Double.compare(floor, next) != 0) {
                double boundary = step == 0 ? -.5 : (step - .5) * length / steps;
                if (Double.isFinite(floor)) {
                    box(start, boundary, floor, alpha);
                }
                start = boundary;
                floor = next;
            }
        }
        if (straight) {
            if (Double.isFinite(floor)) {
                box(start, length + .5, floor, alpha);
            }
            pose.popPose();
        }
    }

    private void box(double start, double end, double floor, float alpha) {
        LevelRenderer.addChainedFilledBoxVertices(pose, fills, start, floor + .02, -.5,
            end, floor + ColonyHighlightState.RIBBON_HEIGHT, .5, rgb[0], rgb[1], rgb[2], alpha);
    }
}

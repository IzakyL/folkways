package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.client.scene.ISceneBlockRenderHook;
import com.lowdragmc.lowdraglib2.client.scene.WorldSceneRenderer.VertexConsumerWrapper;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

/** Animate only the difference between two drawings. Picking, routing and export use the final positions throughout. */
final class EditMotion implements ISceneBlockRenderHook {
    private enum Change { ADDED, REPLACED, REMOVED }

    private static final double STAGGER = .17;
    private static final double SETTLE = .34;
    private static final double FADE = .43;
    private Map<BlockPos, BlockState> previous = Map.of();
    private final Map<BlockPos, Change> changes = new HashMap<>();
    private double elapsed;
    private int bottom;
    private double delay;

    void show(Map<BlockPos, BlockState> cells, boolean animate) {
        var next = new HashMap<BlockPos, BlockState>();
        cells.forEach((at, state) -> {
            if (!state.isAir()) {
                next.put(at, state);
            }
        });
        // A port pick or panel refresh can redraw the same blocks in the middle of an edit.
        if (animate && previous.equals(next)) {
            return;
        }
        changes.clear();
        if (animate) {
            next.forEach((at, state) -> {
                BlockState old = previous.get(at);
                if (old != state) {
                    changes.put(at, old == null ? Change.ADDED : Change.REPLACED);
                }
            });
            for (BlockPos at : previous.keySet()) {
                if (!next.containsKey(at)) {
                    changes.put(at, Change.REMOVED);
                }
            }
            BoundingBox.encapsulatingPositions(changes.keySet()).ifPresent(bounds -> {
                bottom = bounds.minY();
                delay = STAGGER / Math.max(1, bounds.maxY() - bottom);
            });
            elapsed = 0;
        }
        previous = next;
    }

    void advance(double seconds) {
        if (!changes.isEmpty()) {
            elapsed += seconds;
            if (elapsed >= STAGGER + FADE) {
                changes.clear();
            }
        }
    }

    // Each course starts after the one below it. Leave existing blocks in place on material changes.
    private float lift(BlockPos at) {
        double t = Mth.clamp((elapsed - (at.getY() - bottom) * delay) / SETTLE, 0, 1);
        return (float) ((1 - t) * (1 - t) * (1 + 2 * t));
    }

    @Override
    public void applyVertexConsumerWrapper(Level level, BlockPos pos, BlockState state, VertexConsumerWrapper vertices,
            RenderType layer, float partialTicks) {
        if (!changes.isEmpty() && changes.get(pos) == Change.ADDED) {
            vertices.addOffset(0, lift(pos), 0);
        }
    }

    @Override
    public void applyBESR(Level level, BlockPos pos, BlockEntity block, PoseStack pose, float partialTicks) {
        if (!changes.isEmpty() && changes.get(pos) == Change.ADDED) {
            pose.translate(0, lift(pos), 0);
        }
    }

    void draw(PoseStack pose, VertexConsumer buffer) {
        changes.forEach((at, change) -> {
            double age = elapsed - (at.getY() - bottom) * delay;
            float fade = (float) (1 - Mth.clamp(age / FADE, 0, 1));
            if (fade > 0) {
                var cell = new AABB(at);
                switch (change) {
                    case ADDED -> ShipScene.fill(pose, buffer, cell.move(0, lift(at), 0).inflate(.008),
                        ShipLook.GOOD, fade * .34f);
                    case REPLACED -> ShipScene.fill(pose, buffer, cell.inflate(.008), ShipLook.PICKED, fade * .48f);
                    case REMOVED -> ShipScene.fill(pose, buffer, cell.deflate(.48 * (1 - fade)), ShipLook.LACK,
                        fade * .4f);
                }
            }
        });
    }
}

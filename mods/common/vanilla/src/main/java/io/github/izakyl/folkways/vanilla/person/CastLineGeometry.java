package io.github.izakyl.folkways.vanilla.person;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

final class CastLineGeometry {
    private static final double FLOAT_DEPTH = 0.15D;
    private static final double BOB_AMPLITUDE = 0.03D;
    private static final double BOB_PERIOD = 40.0D;

    private static final int SEGMENTS = 16;

    private CastLineGeometry() {
    }

    static boolean casting(ResidentEntity resident, ItemStack stack) {
        return resident.castLine().isPresent() && stack == resident.getMainHandItem()
            && CastLineDrawing.canCast(stack);
    }

    @FunctionalInterface
    interface Vertex {
        void emit(Vector3f position, Vector3f normal);
    }

    // Keep both ends fixed and emit separate segments so batched lines never join adjacent fishers.
    static void emit(Vec3 delta, Vertex vertex) {
        double sag = Math.min(0.25D, delta.horizontalDistance() * 0.10D);
        Vector3f start = strand(delta, sag, 0);
        for (int i = 1; i <= SEGMENTS; i++) {
            Vector3f end = strand(delta, sag, (double) i / SEGMENTS);
            Vector3f normal = new Vector3f(end).sub(start).normalize();
            vertex.emit(start, normal);
            vertex.emit(end, normal);
            start = end;
        }
    }

    private static Vector3f strand(Vec3 delta, double sag, double t) {
        return new Vector3f((float) (delta.x * t), (float) (0.25D + delta.y * t - 4.0D * sag * t * (1.0D - t)),
            (float) (delta.z * t));
    }

    static Vec3 floatPosition(ResidentEntity resident, BlockPos cell, float partialTick) {
        double phase = (resident.level().getGameTime() + partialTick) / BOB_PERIOD * Math.PI * 2.0D;
        double surface = resident.level().getFluidState(cell).getHeight(resident.level(), cell);
        return new Vec3(
            cell.getX() + 0.5D,
            cell.getY() + surface - FLOAT_DEPTH + Math.sin(phase) * BOB_AMPLITUDE,
            cell.getZ() + 0.5D);
    }
}

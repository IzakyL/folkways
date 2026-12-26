package io.github.izakyl.folkways.core.shell.chiselsandbits;

import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

/** Grid operations shared by both native storage formats. */
record VoxelGrid<M>(int size, Materials<M> materials) {
    interface Materials<M> {
        M get(int x, int y, int z);
    }

    interface Target<M> {
        void set(int x, int y, int z, M material);
    }

    boolean matches(VoxelGrid<M> actual) {
        if (actual.size != size) {
            return false;
        }
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                for (int z = 0; z < size; z++) {
                    if (!actual.materials.get(x, y, z).equals(materials.get(x, y, z))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private M sample(int x, int y, int z, int resolution) {
        return materials.get(x * size / resolution, y * size / resolution, z * size / resolution);
    }

    double changed(VoxelGrid<M> actual) {
        int resolution = Math.max(actual.size, size);
        int changed = 0;
        for (int x = 0; x < resolution; x++) {
            for (int y = 0; y < resolution; y++) {
                for (int z = 0; z < resolution; z++) {
                    if (!actual.sample(x, y, z, resolution).equals(sample(x, y, z, resolution))) {
                        changed++;
                    }
                }
            }
        }
        return changed / (double) (resolution * resolution * resolution);
    }

    Map<M, Integer> counts(int paletteSize, BitSet indices, Predicate<M> air, VoxelProcessing.Read read) {
        Map<M, Integer> counts = new LinkedHashMap<>();
        int width = paletteSize <= 1 ? 0 : 32 - Integer.numberOfLeadingZeros(paletteSize - 1);
        if (indices.length() > size * size * size * width) {
            throw new IllegalArgumentException("Excessive voxel palette or indices");
        }
        if (size < 1 || size > 32 || (size & size - 1) != 0) {
            throw new IllegalArgumentException("Unsupported voxel resolution");
        }
        for (int x = 0; x < size; x++) {
            read.check();
            for (int y = 0; y < size; y++) {
                for (int z = 0; z < size; z++) {
                    int index = CandBStructureCodec.paletteIndex(indices, width,
                        x * size * size + y * size + z);
                    if (index >= paletteSize) {
                        throw new IllegalArgumentException("Invalid voxel palette index");
                    }
                    M material = materials.get(x, y, z);
                    if (!air.test(material)) {
                        counts.merge(material, 1, Integer::sum);
                    }
                }
            }
        }
        if (counts.isEmpty() || counts.size() > CandBConfig.value(CandBConfig.MATERIALS)) {
            throw new IllegalArgumentException("Empty or excessive voxel materials");
        }
        return Map.copyOf(counts);
    }

    void turn(Mirror mirror, Rotation rotation, Target<M> target) {
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                for (int z = 0; z < size; z++) {
                    int mx = mirror == Mirror.FRONT_BACK ? size - 1 - x : x;
                    int mz = mirror == Mirror.LEFT_RIGHT ? size - 1 - z : z;
                    int tx = switch (rotation) {
                        case CLOCKWISE_90 -> size - 1 - mz;
                        case CLOCKWISE_180 -> size - 1 - mx;
                        case COUNTERCLOCKWISE_90 -> mz;
                        default -> mx;
                    };
                    int tz = switch (rotation) {
                        case CLOCKWISE_90 -> mx;
                        case CLOCKWISE_180 -> size - 1 - mz;
                        case COUNTERCLOCKWISE_90 -> size - 1 - mx;
                        default -> mz;
                    };
                    target.set(tx, y, tz, materials.get(x, y, z));
                }
            }
        }
    }
}

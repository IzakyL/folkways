package io.github.izakyl.folkways.core.build;

import java.util.Arrays;
import java.util.List;

/** A map-colour relief. Project the three visible faces of each voxel into a small, clipped depth buffer. */
final class BlueprintImage {
    record Voxel(double x, double y, double z, int rgb) {
    }

    private record Axis(double x, double y, double depth) {
    }

    private final int width;
    private final int height;
    private final int[] pixels;
    private final double[] depths;

    BlueprintImage(int width, int height) {
        this.width = width;
        this.height = height;
        pixels = new int[width * height];
        depths = new double[pixels.length];
    }

    int pixel(int x, int y) {
        return pixels[y * width + x];
    }

    void render(List<Voxel> voxels, double yaw, double pitch, double scale) {
        Arrays.fill(pixels, 0);
        Arrays.fill(depths, Double.NEGATIVE_INFINITY);
        double cos = Math.cos(yaw);
        double sin = Math.sin(yaw);
        double rise = Math.sin(pitch);
        double flat = Math.cos(pitch);
        Axis east = new Axis(scale * cos, scale * rise * sin, flat * sin);
        Axis up = new Axis(0, -scale * flat, rise);
        Axis south = new Axis(-scale * sin, scale * rise * cos, flat * cos);
        for (Voxel block : voxels) {
            double x = width * 0.5 + block.x * east.x + block.z * south.x;
            double y = height * 0.5 + block.x * east.y + block.y * up.y + block.z * south.y;
            double depth = block.x * east.depth + block.y * up.depth + block.z * south.depth;
            face(x, y, depth, east, up, south, shade(block.rgb, 172));
            face(x, y, depth, south, east, up, shade(block.rgb, 213));
            face(x, y, depth, up, south, east, 0xFF000000 | block.rgb);
        }
    }

    private static int shade(int rgb, int brightness) {
        int rb = ((rgb & 0xFF00FF) * brightness >>> 8) & 0xFF00FF;
        int green = ((rgb & 0xFF00) * brightness >>> 8) & 0xFF00;
        return 0xFF000000 | rb | green;
    }

    private void face(double x, double y, double depth, Axis normal, Axis a, Axis b, int color) {
        double determinant = a.x * b.y - a.y * b.x;
        if (Math.abs(determinant) < 1e-9) {
            return;
        }

        // Pick the nearer of the two parallel faces. Pixel samples are at half-integer coordinates.
        double side = Math.copySign(0.5, normal.depth);
        x += side * normal.x - 0.5;
        y += side * normal.y - 0.5;
        depth += side * normal.depth;
        double halfWidth = (Math.abs(a.x) + Math.abs(b.x)) / 2;
        double halfHeight = (Math.abs(a.y) + Math.abs(b.y)) / 2;
        int right = Math.min(width - 1, (int) Math.floor(x + halfWidth));
        int bottom = Math.min(height - 1, (int) Math.floor(y + halfHeight));
        int left = Math.max(0, (int) Math.ceil(x - halfWidth));
        for (int row = Math.max(0, (int) Math.ceil(y - halfHeight)); row <= bottom; row++) {
            for (int col = left; col <= right; col++) {
                // Invert the projected axes to recover the sample's position on the face.
                double u = ((col - x) * b.y - (row - y) * b.x) / determinant;
                double v = ((row - y) * a.x - (col - x) * a.y) / determinant;
                if (Math.abs(u) <= 0.5000001 && Math.abs(v) <= 0.5000001) {
                    double z = depth + u * a.depth + v * b.depth;
                    int index = row * width + col;
                    if (z > depths[index]) {
                        depths[index] = z;
                        pixels[index] = color;
                    }
                }
            }
        }
    }
}

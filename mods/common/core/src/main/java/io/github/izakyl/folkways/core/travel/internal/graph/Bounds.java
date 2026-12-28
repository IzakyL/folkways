package io.github.izakyl.folkways.core.travel.internal.graph;

import net.minecraft.core.BlockPos;

// {@code hemmed}: more ground could be walked to from here, were it not a work area the public ways are closed over.
record Bounds(int westmost, int lowest, int northmost, int eastmost, int highest, int southmost, boolean hemmed) {

    static Bounds around(int x, int y, int z) {
        return new Bounds(x, y, z, x, y, z, false);
    }

    Bounds reaching(int x, int y, int z) {
        return new Bounds(Math.min(westmost, x), Math.min(lowest, y), Math.min(northmost, z),
            Math.max(eastmost, x), Math.max(highest, y), Math.max(southmost, z), hemmed);
    }

    Bounds besideWork() {
        return new Bounds(westmost, lowest, northmost, eastmost, highest, southmost, true);
    }

    Bounds with(Bounds other) {
        Bounds both = reaching(other.westmost, other.lowest, other.northmost)
            .reaching(other.eastmost, other.highest, other.southmost);
        return other.hemmed ? both.besideWork() : both;
    }

    boolean holds(BlockPos cell) {
        return cell.getX() >= westmost && cell.getX() <= eastmost
            && cell.getY() >= lowest && cell.getY() <= highest
            && cell.getZ() >= northmost && cell.getZ() <= southmost;
    }
}

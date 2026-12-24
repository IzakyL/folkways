package io.github.izakyl.folkways.core.facility.api.linkage;

import java.util.function.IntToDoubleFunction;

/** Transfers are sampled exhaustively at the sixteen redstone strengths. */
public final class Tables {
    private Tables() {
    }

    public static double[] of(IntToDoubleFunction function) {
        double[] result = new double[16];
        for (int i = 0; i < result.length; i++) {
            result[i] = function.applyAsDouble(i);
        }
        return result;
    }

    public static double[] identity() {
        return of(i -> i);
    }

    public static double[] wire() {
        return of(i -> Math.max(0, i - 1));
    }

    public static double[] repeater() {
        return of(i -> i == 0 ? 0 : 15);
    }

    public static double[] comparator(int side, boolean subtract) {
        return of(i -> subtract ? Math.max(0, i - side) : i >= side ? i : 0);
    }

    public static double[] analogTransmission() {
        // Simulated 1.3.x: no signal passes rotation unchanged, full signal disconnects the output.
        return of(i -> i == 0 ? 1 : i == 15 ? 0 : 1 - i / 16.0);
    }

    public static double[] chainGearshift(boolean inverse) {
        return of(i -> {
            double ratio = i == 0 ? 1 : 1 + (i + 1) / 16.0;
            return inverse ? 1 / ratio : ratio;
        });
    }

    public static double[] compose(double[] first, double[] second) {
        return of(i -> second[(int) first[i]]);
    }

    public static int[] redstone(double[] table) {
        if (table.length != 16) {
            throw new IllegalArgumentException("Redstone tables have sixteen entries");
        }
        int[] result = new int[16];
        for (int i = 0; i < 16; i++) {
            if (table[i] < 0 || table[i] > 15 || table[i] != Math.rint(table[i])) {
                throw new IllegalArgumentException("Not a redstone strength: " + table[i]);
            }
            result[i] = (int) table[i];
        }
        return result;
    }

    public static double[] compose(double[] first, int[] second) {
        return of(i -> second[(int) first[i]]);
    }

    public static boolean monotone(double[] table) {
        boolean increasing = true;
        boolean decreasing = true;
        for (int i = 1; i < table.length; i++) {
            increasing &= table[i] >= table[i - 1];
            decreasing &= table[i] <= table[i - 1];
        }
        return increasing || decreasing;
    }

    public static double normalized(double[] table, int level) {
        double minimum = Math.min(table[0], table[15]);
        double range = Math.abs(table[15] - table[0]);
        return range == 0 ? 0 : (table[level] - minimum) / range;
    }

    public static int nearest(double[] table, double target) {
        int best = 0;
        for (int i = 1; i < table.length; i++) {
            if (Math.abs(normalized(table, i) - target) < Math.abs(normalized(table, best) - target)) {
                best = i;
            }
        }
        return best;
    }
}

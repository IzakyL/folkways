package io.github.izakyl.folkways.core.world.api;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** An optional, main-thread measurement of actual hook work in one region, independent of other colonies. */
public final class RegionalHookMetrics implements AutoCloseable {
    private static RegionalHookMetrics active;

    private final ServerLevel level;
    private final BoundingBox bounds;
    private final Map<Long, long[]> sections;
    private long marks;
    private long colonyLookups;
    private long subscriptions;

    private RegionalHookMetrics(ServerLevel level, BoundingBox bounds) {
        this.level = level;
        this.bounds = bounds;
        sections = BlockWatch.Shape.box(bounds).sections();
    }

    public static RegionalHookMetrics start(ServerLevel level, BoundingBox bounds) {
        if (active != null) {
            throw new IllegalStateException("a regional hook measurement is already active");
        }
        active = new RegionalHookMetrics(level, bounds);
        return active;
    }

    public long marks() {
        return marks;
    }

    public long colonyLookups() {
        return colonyLookups;
    }

    public long subscriptions() {
        return subscriptions;
    }

    public static void marked(ServerLevel level, BlockPos cell) {
        if (active != null && active.level == level && active.bounds.isInside(cell)) {
            active.marks++;
        }
    }

    public static void colonyLookup(ServerLevel level, BlockPos cell) {
        if (active != null && active.level == level && active.bounds.isInside(cell)) {
            active.colonyLookups++;
        }
    }

    static void subscribed(ServerLevel level, Map<Long, long[]> shape) {
        if (active != null && active.level == level && overlaps(active.sections, shape)) {
            active.subscriptions++;
        }
    }

    static boolean overlaps(Map<Long, long[]> first, Map<Long, long[]> second) {
        for (var section : first.entrySet()) {
            long[] other = second.get(section.getKey());
            if (other != null) {
                long[] cells = section.getValue();
                for (int i = 0; i < cells.length; i++) {
                    if ((cells[i] & other[i]) != 0) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public void close() {
        if (active == this) {
            active = null;
        }
    }
}

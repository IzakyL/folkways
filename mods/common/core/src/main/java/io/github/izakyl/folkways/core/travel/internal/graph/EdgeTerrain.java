package io.github.izakyl.folkways.core.travel.internal.graph;

import io.github.izakyl.folkways.core.resident.api.Gait;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.core.world.api.Realm;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.TrapDoorBlock;

final class EdgeTerrain {

    private static final long FAST = Interests.register("travel_fast", state -> state.is(Gait.FAST_WALK));
    private static final long SPECIAL = Interests.register("travel_special", state ->
        state.getBlock() instanceof CampfireBlock || state.getBlock() instanceof TrapDoorBlock);
    private static final long INTEREST = Interests.SOLID | Interests.PASSABLE | Interests.DOOR
        | Interests.FLUID | Interests.FOOTING | Interests.FENCE_GATE | FAST | SPECIAL;

    private final ServerLevel level;
    private final Realm realm;
    private final Bulk bulk;
    private final Map<Long, Section> sections = new HashMap<>();
    private final Set<Long> reshaping = new HashSet<>();
    private final Set<Object> dirty = new HashSet<>();

    private static final class Section {
        final Map<Long, Set<Object>> cells = new HashMap<>();
        BlockWatch.Handle handle;
    }

    EdgeTerrain(ServerLevel level, Realm realm, Bulk bulk) {
        this.level = level;
        this.realm = realm;
        this.bulk = bulk;
    }

    // Include the body volume, support, head clearance and the neighbours consulted for diagonal steps,
    // dynamic shapes and danger path types. Long inferred joins are sampled along their line; surveyed
    // joins instead retain the union of the actual individual steps.
    LongSet between(long from, long to) {
        LongSet result = new LongOpenHashSet();
        Ground ground = Ground.of(level, realm).orElse(null);
        if (ground == null) {
            return result;
        }
        BlockPos a = ground.toStorage(BlockPos.of(from));
        BlockPos b = ground.toStorage(BlockPos.of(to));
        int steps = Math.max(1, Math.max(Math.abs(a.getX() - b.getX()),
            Math.max(Math.abs(a.getY() - b.getY()), Math.abs(a.getZ() - b.getZ()))));
        for (int step = 0; step <= steps; step++) {
            double t = (double) step / steps;
            BlockPos center = BlockPos.containing(a.getX() + (b.getX() - a.getX()) * t,
                a.getY() + (b.getY() - a.getY()) * t, a.getZ() + (b.getZ() - a.getZ()) * t);
            int side = 1 + bulk.width() / 2;
            for (BlockPos cell : BlockPos.betweenClosed(center.offset(-side, -1, -side),
                    center.offset(side, bulk.height() + 1, side))) {
                result.add(cell.asLong());
            }
        }
        return result;
    }

    void add(Object edge, LongSet cells) {
        for (long cell : cells) {
            long key = SectionPos.asLong(BlockPos.of(cell));
            Section section = sections.computeIfAbsent(key, ignored -> new Section());
            section.cells.computeIfAbsent(cell, ignored -> {
                reshaping.add(key);
                return new HashSet<>();
            }).add(edge);
        }
    }

    void remove(Object edge, LongSet cells) {
        dirty.remove(edge);
        if (cells == null) {
            return;
        }
        for (long cell : cells) {
            long key = SectionPos.asLong(BlockPos.of(cell));
            Section section = sections.get(key);
            Set<Object> edges = section.cells.get(cell);
            if (edges.remove(edge) && edges.isEmpty()) {
                section.cells.remove(cell);
                reshaping.add(key);
            }
        }
    }

    void sync() {
        for (long key : reshaping) {
            Section section = sections.get(key);
            if (section.cells.isEmpty()) {
                if (section.handle != null) {
                    section.handle.close();
                }
                sections.remove(key);
                continue;
            }
            List<BlockPos> cells = new ArrayList<>(section.cells.size());
            section.cells.keySet().forEach(cell -> cells.add(BlockPos.of(cell)));
            BlockWatch.Shape shape = BlockWatch.Shape.cells(cells);
            if (section.handle == null) {
                section.handle = BlockWatch.immediate(level, shape, INTEREST, changes -> changed(section, changes));
            } else {
                section.handle.reshape(shape);
            }
        }
        reshaping.clear();
    }

    private void changed(Section section, List<BlockWatch.Change> changes) {
        for (BlockWatch.Change change : changes) {
            if (change.rebuild()) {
                section.cells.values().forEach(dirty::addAll);
            } else {
                Set<Object> edges = section.cells.get(change.cell().asLong());
                if (edges != null) {
                    dirty.addAll(edges);
                }
            }
        }
    }

    Set<Object> drain() {
        Set<Object> retired = new HashSet<>(dirty);
        dirty.clear();
        return retired;
    }

    void close() {
        for (Section section : sections.values()) {
            if (section.handle != null) {
                section.handle.close();
            }
        }
        sections.clear();
        reshaping.clear();
        dirty.clear();
    }
}

package io.github.izakyl.folkways.vanilla.damagecontrol;

import io.github.izakyl.folkways.core.front.api.ZoneView;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Bounded initial/rebuild inspections, with fire writes tracked independently of repair baselines. */
final class FireSurvey {
    @FunctionalInterface
    interface Inspection {
        void accept(ZoneView zone, BlockPos pos, BlockState state);
    }

    private static final long FIRE = Interests.register("protection_fire", FireSurvey::fire);

    private static final class Area {
        final ZoneView zone;
        final boolean extinguish;
        final Set<BlockPos> pending = new LinkedHashSet<>();
        Iterator<BlockPos> cursor;

        Area(ZoneView zone, boolean extinguish) {
            this.zone = zone;
            this.extinguish = extinguish;
            pending.addAll(zone.cells());
        }
    }

    private final Map<UUID, Area> areas = new LinkedHashMap<>();
    private final Map<BlockPos, WorldPos> covered = new LinkedHashMap<>();
    private final Set<WorldPos> fires = new LinkedHashSet<>();
    private final Set<BlockPos> pendingFire = new LinkedHashSet<>();
    private BlockWatch.Handle fireWatch;
    private BlockWatch.Handle rebuildWatch;
    private ServerLevel level;
    private int turn;

    private void coverage(ServerLevel level, List<? extends ZoneView> zones) {
        if (this.level != level) {
            close();
            this.level = level;
        }
        boolean changed = areas.size() != zones.size();
        Map<UUID, Area> next = new LinkedHashMap<>();
        for (ZoneView zone : zones) {
            boolean extinguish = zone.settings().flag("extinguish");
            Area previous = areas.get(zone.id());
            if (previous == null || previous.zone != zone || previous.extinguish != extinguish) {
                previous = new Area(zone, extinguish);
                changed = true;
            }
            next.put(zone.id(), previous);
        }
        if (!changed) {
            return;
        }
        areas.clear();
        areas.putAll(next);
        Map<BlockPos, WorldPos> protecting = new LinkedHashMap<>();
        Set<BlockPos> all = new LinkedHashSet<>();
        for (Area area : areas.values()) {
            all.addAll(area.zone.cells());
            if (area.extinguish) {
                for (BlockPos cell : area.zone.cells()) {
                    protecting.put(cell, area.zone.at(cell));
                }
            }
        }
        fires.retainAll(new LinkedHashSet<>(protecting.values()));
        pendingFire.retainAll(protecting.keySet());
        protecting.forEach((cell, at) -> {
            if (!at.equals(covered.get(cell))) {
                pendingFire.add(cell);
            }
        });
        covered.clear();
        covered.putAll(protecting);

        if (fireWatch == null) {
            fireWatch = BlockWatch.immediate(level, BlockWatch.Shape.cells(covered.keySet()), FIRE,
                changes -> {
                    for (var change : changes) {
                        if (change.rebuild()) {
                            for (BlockPos cell : covered.keySet()) {
                                if (inSection(cell, change.section())) {
                                    fires.remove(covered.get(cell));
                                    pendingFire.add(cell);
                                }
                            }
                        } else if (covered.containsKey(change.cell())) {
                            pendingFire.remove(change.cell());
                            update(covered.get(change.cell()), change.after());
                        }
                    }
                });
        } else {
            fireWatch.reshape(BlockWatch.Shape.cells(covered.keySet()));
        }
        // ChangeCauses handles real writes. This subscription only queues baseline/initial device inspections
        // when the world cannot supply its previous changes (section load or data reload).
        if (rebuildWatch == null) {
            rebuildWatch = BlockWatch.immediate(level, BlockWatch.Shape.cells(all), 0, changes -> {
                for (var change : changes) {
                    if (change.rebuild()) {
                        for (Area area : areas.values()) {
                            for (BlockPos cell : area.zone.cells()) {
                                if (inSection(cell, change.section())) {
                                    area.pending.add(cell);
                                }
                            }
                        }
                    }
                }
            });
        } else {
            rebuildWatch.reshape(BlockWatch.Shape.cells(all));
        }
    }

    private static boolean inSection(BlockPos cell, SectionPos section) {
        return section == null || section.asLong() == SectionPos.asLong(cell);
    }

    private void update(WorldPos at, BlockState state) {
        if (fire(state)) {
            fires.add(at);
        } else {
            fires.remove(at);
        }
    }

    int scan(ServerLevel level, List<? extends ZoneView> zones, int budget, Inspection inspect) {
        return scan(level, zones, budget, inspect, null);
    }

    int scan(ServerLevel level, List<? extends ZoneView> zones, int budget, Inspection initial, Inspection periodic) {
        coverage(level, zones);
        List<Area> active = List.copyOf(areas.values());
        int read = 0;
        int idle = 0;
        while (read < budget && idle < active.size()) {
            Area area = active.get(Math.floorMod(turn++, active.size()));
            Iterator<BlockPos> pending = area.pending.iterator();
            boolean first = pending.hasNext();
            if (!first && (periodic == null || area.zone.cells().isEmpty())) {
                idle++;
                continue;
            }
            idle = 0;
            BlockPos pos;
            if (first) {
                pos = pending.next();
                pending.remove();
            } else {
                if (area.cursor == null || !area.cursor.hasNext()) {
                    area.cursor = area.zone.cells().iterator();
                }
                pos = area.cursor.next();
            }
            read++;
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (pendingFire.remove(pos) && covered.containsKey(pos)) {
                update(covered.get(pos), state);
            }
            if (first) {
                initial.accept(area.zone, pos, state);
            } else {
                periodic.accept(area.zone, pos, state);
            }
        }
        return read;
    }

    void reconcile(ServerLevel level) {
        fires.removeIf(at -> !at.in(level) || !level.isLoaded(at.block(level))
            || !fire(level.getBlockState(at.block(level))));
    }

    Set<WorldPos> fires() {
        return Collections.unmodifiableSet(fires);
    }

    void close() {
        if (fireWatch != null) {
            fireWatch.close();
            fireWatch = null;
        }
        if (rebuildWatch != null) {
            rebuildWatch.close();
            rebuildWatch = null;
        }
        areas.clear();
        covered.clear();
        fires.clear();
        pendingFire.clear();
        level = null;
    }

    static boolean fire(BlockState state) {
        return state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE);
    }
}

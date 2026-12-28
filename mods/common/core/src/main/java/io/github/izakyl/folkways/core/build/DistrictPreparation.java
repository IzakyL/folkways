package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictGroundwork;
import io.github.izakyl.folkways.core.build.district.DistrictGroundwork.Plan;
import io.github.izakyl.folkways.core.build.district.DistrictGroundwork.Settings;
import io.github.izakyl.folkways.core.build.district.DistrictGroundwork.Stage;
import io.github.izakyl.folkways.core.build.district.DistrictKind;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyContext;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Groundwork districts worked by residents through the zones a gameplay module puts down for them: first a zone that
 * fells the trees and hauls what they drop, then, from one plan read once the trees are down, a zone that clears and
 * one that fills, which the module turns into build orders of drawings named {@link #DRAWING}. Work starts once the
 * work before has no zone and no such order left, and only when the ground still asks for it; once none is left the
 * district is let go ({@link Districts#prepared}). Which work ran is kept only
 * while the server runs: after a restart a stage may run once more, and finds less to do.
 */
public final class DistrictPreparation {

    /** The name the drawings filed for clearing and filling carry, by which their orders are known. */
    public static final String DRAWING = "groundwork";

    /** What a zone put down for a groundwork district does. */
    public enum Work {
        FELL, CLEAR, FILL
    }

    /** Puts down, or moves, the zone of that id over those cells doing that work, hauling too when asked. */
    @FunctionalInterface
    public interface Zones {
        void put(ServerLevel level, UUID zone, Work work, Set<BlockPos> cells, boolean haul);
    }

    private final Colony colony;
    private final Map<UUID, Set<Stage>> ran = new HashMap<>();
    private final Map<UUID, District> plans = new HashMap<>();

    // Preparation may need to file its first zone, or the next one after the previous zone retired.
    public static void activate(ColonyContext scope) {
        scope.activeWhileKept(Districts.ID, tag -> Districts.all(scope.colony()).stream()
            .anyMatch(district -> DistrictKinds.find(district.kind()).filter(DistrictGroundwork::groundwork).isPresent()));
    }

    public DistrictPreparation(Colony colony) {
        this.colony = colony;
    }

    public void advance(MinecraftServer server, Zones zones) {
        ColonyFront front = ColonyFront.of(colony);
        Set<UUID> seen = new HashSet<>();
        for (District district : Districts.all(colony)) {
            DistrictKind kind = DistrictKinds.find(district.kind()).filter(DistrictGroundwork::groundwork).orElse(null);
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, district.dimension()));
            if (kind == null || level == null) {
                continue;
            }
            seen.add(district.id());
            District previous = plans.put(district.id(), district);
            if (previous != null && (!previous.cells().equals(district.cells())
                    || !previous.knobs().equals(district.knobs()))) {
                ran.remove(district.id());
            }
            Set<Cell> area = district.floorCells();
            if (area.stream().anyMatch(cell -> !level.hasChunkAt(cell.x(), cell.z()))
                    || Arrays.stream(Stage.values()).anyMatch(stage ->
                        front.zone(DistrictGroundwork.zone(district.id(), stage)).isPresent())
                    || BuildOrders.openWithin(colony, level, DRAWING, box(level, area))) {
                continue;
            }
            Settings settings = Settings.of(kind, district.knobs());
            Plan plan = DistrictGroundwork.plan(level, area, settings, DistrictGroundwork.held(colony, level));
            Set<Stage> done = ran.computeIfAbsent(district.id(), id -> EnumSet.noneOf(Stage.class));
            // Clearing and filling are worked out from the one plan read after the felling and filed together, so
            // the grading the plan settles on is the one the ground ends at.
            List<Stage> next = !done.contains(Stage.FELL) && DistrictGroundwork.asks(plan, Stage.FELL)
                ? List.of(Stage.FELL)
                : done.contains(Stage.CLEAR) ? List.of()
                : Stream.of(Stage.CLEAR, Stage.FILL).filter(stage -> DistrictGroundwork.asks(plan, stage)).toList();
            if (next.isEmpty()) {
                ran.remove(district.id());
                Districts.prepared(colony, district.id());
                continue;
            }
            done.add(Stage.FELL);
            if (!next.contains(Stage.FELL)) {
                done.add(Stage.CLEAR);
                done.add(Stage.FILL);
            }
            for (Stage stage : next) {
                zones.put(level, DistrictGroundwork.zone(district.id(), stage), Work.valueOf(stage.name()),
                    cells(plan, stage), stage == Stage.FELL && settings.haul());
            }
        }
        ran.keySet().retainAll(seen);
        plans.keySet().retainAll(seen);
    }

    private static Set<BlockPos> cells(Plan plan, Stage stage) {
        return switch (stage) {
            // Trees are felled from the foot of the trunk and their drops lie about it.
            case FELL -> {
                Set<BlockPos> cells = new HashSet<>();
                plan.feet().forEach((cell, feet) -> {
                    cells.add(new BlockPos(cell.x(), feet, cell.z()));
                    cells.add(new BlockPos(cell.x(), feet + 1, cell.z()));
                });
                cells.addAll(plan.trunks());
                yield cells;
            }
            case CLEAR -> plan.clear();
            case FILL -> plan.fill();
        };
    }

    private static BoundingBox box(ServerLevel level, Set<Cell> area) {
        int minX = area.stream().mapToInt(Cell::x).min().orElse(0);
        int maxX = area.stream().mapToInt(Cell::x).max().orElse(0);
        int minZ = area.stream().mapToInt(Cell::z).min().orElse(0);
        int maxZ = area.stream().mapToInt(Cell::z).max().orElse(0);
        return new BoundingBox(minX, level.getMinBuildHeight(), minZ, maxX, level.getMaxBuildHeight(), maxZ);
    }
}

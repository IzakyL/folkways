package io.github.izakyl.folkways.vanilla.pasture;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.front.api.FrontView;
import io.github.izakyl.folkways.core.front.api.PastDay;
import io.github.izakyl.folkways.core.front.api.ZoneView;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.vanilla.world.GeometryCache;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Fixed hive work shares the herding trade, but needs no animal enclosure or head count. */
final class Apiaries {
    private record Harvest(UUID zone, boolean bottles, ApiaryHarvestNode node) { }
    private record Tally(int hives, int ripe, int unsafe) { }

    static final long HIVE = Interests.register("apiary_hive", state -> state.getBlock() instanceof BeehiveBlock);
    private record HiveReading(boolean ripe, boolean smokey) { }
    private final GeometryCache<WorldPos, Boolean> discovery = new GeometryCache<>();
    private final GeometryCache<WorldPos, HiveReading> readings = new GeometryCache<>();
    private final GeometryCache<WorldPos, Optional<Stances>> workplaces = new GeometryCache<>();
    private final ApiaryCampfires campfires;
    private final PastDay made;
    private final Runnable changed;
    private final Map<WorldPos, Harvest> harvests = new LinkedHashMap<>();
    private final Map<UUID, ResourceKey<Level>> dimensions = new LinkedHashMap<>();
    private final Map<UUID, Tally> tallies = new LinkedHashMap<>();

    Apiaries(Colony colony, PastDay made, Runnable changed) {
        this.campfires = new ApiaryCampfires(colony);
        this.made = made;
        this.changed = changed;
    }

    void refresh(ColonyView view, FrontView front) {
        Set<WorldPos> standing = new LinkedHashSet<>();
        Set<WorldPos> marked = new LinkedHashSet<>();
        Set<UUID> zones = new LinkedHashSet<>();
        for (ZoneView zone : front.zonesIn(view.level())) {
            if (!zone.delegation().equals(PastureContent.APIARY)) continue;
            zones.add(zone.id());
            dimensions.put(zone.id(), view.dimension());
            boolean bottles = zone.settings().choice(PastureContent.PRODUCT.key())
                .equals(ResourceLocation.withDefaultNamespace("honey_bottle"));
            int hives = 0;
            int ripe = 0;
            int unsafe = 0;
            for (BlockPos cell : zone.cells()) {
                WorldPos at = zone.at(cell);
                if (!at.in(view.level())) {
                    continue;
                }
                BlockPos pos = at.block(view.level());
                marked.add(at);
                boolean found = discovery.get(at, view.level(), pos, () -> BlockWatch.Shape.cells(List.of(pos)),
                    HIVE, () -> view.level().isLoaded(pos)
                        && view.level().getBlockState(pos).getBlock() instanceof BeehiveBlock);
                if (!found) {
                    continue;
                }
                HiveReading reading = readings.get(at, view.level(), pos,
                    () -> BlockWatch.Shape.box(BoundingBox.fromCorners(pos.below(5), pos)),
                    HIVE | ApiaryCampfires.SMOKE, () -> new HiveReading(
                        view.level().getBlockState(pos).getValue(BeehiveBlock.HONEY_LEVEL) == 5,
                        CampfireBlock.isSmokeyPos(view.level(), pos)));
                hives++;
                if (!reading.smokey()) {
                    unsafe++;
                }
                if (reading.ripe()) {
                    ripe++;
                }
                if (!standing.add(at)) continue;
                var footings = workplaces.get(at, view.level(), pos, () -> Reach.workableShape(pos),
                    GeometryCache.FOOTING, () -> Stances.of(view.level(), Reach.workableCells(view.level(), pos)));
                Harvest previous = harvests.get(at);
                if (previous != null && (!previous.zone().equals(zone.id()) || previous.bottles() != bottles
                    || !previous.node().claimed() && !footings.equals(Optional.of(previous.node().spec().stances())))) {
                    previous.node().retire();
                    harvests.remove(at);
                    previous = null;
                }
                if (previous == null) {
                    footings.ifPresent(stances ->
                        harvests.put(at, new Harvest(zone.id(), bottles,
                            new ApiaryHarvestNode(at, stances, bottles, made, changed))));
                }
            }
            tallies.put(zone.id(), new Tally(hives, ripe, unsafe));
        }
        workplaces.retain(at -> !at.in(view.level()) || standing.contains(at));
        discovery.retain(at -> !at.in(view.level()) || marked.contains(at));
        readings.retain(at -> !at.in(view.level()) || standing.contains(at));
        campfires.refresh(view, List.copyOf(standing));
        harvests.entrySet().removeIf(entry -> {
            if (!entry.getKey().in(view.level()) || standing.contains(entry.getKey())) return false;
            entry.getValue().node().retire();
            return true;
        });
        dimensions.entrySet().removeIf(entry -> {
            if (!entry.getValue().equals(view.dimension()) || zones.contains(entry.getKey())) return false;
            tallies.remove(entry.getKey());
            return true;
        });
    }

    List<Grown> goals(ColonyView view) {
        List<Grown> goals = new ArrayList<>();
        harvests.forEach((at, harvest) -> {
            if (at.in(view.level()) && harvest.node().readiness(view.level()).isReady()) goals.add(Grown.of(harvest.node()).atFacility(harvest.zone()));
        });
        return List.copyOf(goals);
    }

    List<Line> lines(ZoneView zone) {
        Tally tally = tallies.getOrDefault(zone.id(), new Tally(0, 0, 0));
        List<Line> lines = new ArrayList<>();
        lines.add(Line.text(Component.translatable("folkways.apiary.status.summary", tally.hives(), tally.ripe())));
        if (tally.unsafe() > 0) {
            lines.add(Line.text(Component.translatable("folkways.apiary.status.smoke_missing", tally.unsafe())));
        }
        return List.copyOf(lines);
    }

    void close() {
        discovery.close();
        readings.close();
        workplaces.close();
        campfires.close();
        harvests.values().forEach(harvest -> harvest.node().retire());
        harvests.clear();
        tallies.clear();
        dimensions.clear();
    }
}

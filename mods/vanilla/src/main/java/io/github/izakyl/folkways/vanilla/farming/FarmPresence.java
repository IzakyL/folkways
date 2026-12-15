package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.FieldFence;
import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.colony.api.Sweep;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.vanilla.compost.SeedReserves;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.world.api.Loaded;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.front.api.FrontView;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.PastDay;
import io.github.izakyl.folkways.core.front.api.Settings;
import io.github.izakyl.folkways.core.front.api.ZoneView;
import io.github.izakyl.folkways.core.card.api.notice.Line;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

public final class FarmPresence implements HoldingKind {

    private static final String TAG_MADE = "made";

    // Plots with different harvest or clearing choices are worked as different fields.
    private record FieldKey(ResourceKey<Level> dimension, ResourceLocation crop, ResourceLocation harvest,
            Tillage.Clearing clearing) {
    }

    private record ZoneKey(UUID id, ResourceKey<Level> dimension) { }

    private record Capacity(Set<BlockPos> cells, ResourceLocation crop, long sweep, Map<Item, Long> seeds) { }

    private final Map<ZoneKey, Capacity> capacities = new LinkedHashMap<>();
    private final Colony colony;
    private final MinecraftServer server;

    private final Sweep sweep;

    private final Map<FieldKey, Field> fields = new LinkedHashMap<>();
    private final Map<FieldKey, List<ZoneView>> zones = new LinkedHashMap<>();

    private final Map<UUID, BonemealBudget> budgets = new LinkedHashMap<>();

    private final PastDay made = new PastDay();

    private long sweeps;

    FarmPresence(Colony colony, MinecraftServer server) {
        this.colony = colony;
        this.server = server;
        PastDay.tally(colony, made);
        this.sweep = new Sweep(colony, FarmingContent.ID, 100);
        Reader kept = Reader.of(colony.kept(FarmingContent.ID));
        if (!kept.keys().isEmpty()) {
            made.load(kept.child(TAG_MADE).orElseThrow());
        }
    }

    @Override
    public List<Line> lines(Held held, ColonyView view) {
        return held.zone().filter(zone -> zone.delegation().equals(FarmingContent.PLOT))
            .map(zone -> {
                List<Line> lines = new ArrayList<>(made.lines(zone, view));
                int cap = zone.settings().count(FarmingContent.BONE_MEAL_PER_DAY.key());
                if (cap > 0) {
                    BonemealBudget budget = budgets.get(zone.id());
                    lines.add(Line.text(Component.translatable(
                        "folkways.farm.bone_meal_today", budget == null ? 0 : budget.used(view.level()), cap)));
                }
                return List.copyOf(lines);
            }).orElseGet(List::of);
    }

    @Override
    public void completeField(ServerLevel level, ZoneView zone, Set<BlockPos> painted) {
        Set<Cell> fence = Districts.all(colony).stream().filter(district -> district.id().equals(zone.id()))
            .findFirst().map(FieldFence::ring).orElseGet(Set::of);
        painted.stream().filter(level::isLoaded).findFirst()
            .flatMap(at -> Crop.of(level, at, zone.settings().choice(FarmingContent.CROP)))
            .ifPresent(crop -> FieldPrinting.complete(level, zone, painted, crop, fence));
        sweep.nudge();
    }

    public void tick(MinecraftServer server) {
        sweep.tick(server, this::refresh, this::goals);
    }

    void refresh(MinecraftServer server) {
        if (!colony.inventory().snapshot().coverage().complete()) {
            colony.inventory().ensureObserved();
            return;
        }
        long stamp = ++sweeps;
        FrontView front = Fronts.of(colony);
        Set<FieldKey> chosen = new LinkedHashSet<>();
        zones.clear();
        Set<UUID> present = new LinkedHashSet<>();
        for (ColonyView view : colony.views(server)) {
            ServerLevel level = view.level();
            for (ZoneView plot : front.zonesIn(view.level())) {
                if (plot.delegation().equals(FarmingContent.PLOT)) {
                    present.add(plot.id());
                    scan(level, plot, stamp).ifPresent(key -> {
                        chosen.add(key);
                        zones.computeIfAbsent(key, ignored -> new ArrayList<>()).add(plot);
                    });
                }
            }
        }
        Set<UUID> active = new LinkedHashSet<>();
        zones.values().forEach(plots -> plots.forEach(zone -> active.add(zone.id())));
        budgets.entrySet().removeIf(entry -> {
            if (!active.contains(entry.getKey())) entry.getValue().close();
            return !present.contains(entry.getKey());
        });
        retireAllBut(chosen);
        for (Field field : fields.values()) {
            field.settle(stamp);
        }
        keepMade();
    }

    public void closed(Closing why) {
        made.untally();
        budgets.values().forEach(BonemealBudget::close);
        budgets.clear();
        retireAllBut(Set.of());
        keepMade();
    }

    private void keepMade() {
        if (made.consumeChanged()) {
            colony.keep(FarmingContent.ID, Writer.of().blob(TAG_MADE, made.save()).tag());
        }
    }

    private void retireAllBut(Set<FieldKey> chosen) {
        fields.entrySet().removeIf(entry -> {
            if (chosen.contains(entry.getKey())) return false;
            entry.getValue().close();
            return true;
        });
    }

    /**
     * The seeds every farm plot growing this seed needs to be sown in full once more, whatever already stands in it;
     * empty when no plot grows it.
     */
    public static java.util.OptionalLong seedCapacity(Colony colony, Item seed) {
        return colony.service(FarmingContent.ID, FarmPresence.class)
            .map(presence -> presence.capacity(SeedReserves.canonical(seed))).orElse(java.util.OptionalLong.empty());
    }

    private java.util.OptionalLong capacity(Item seed) {
        long total = 0;
        boolean grown = false;
        Set<ZoneKey> present = new LinkedHashSet<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (ZoneView zone : Fronts.of(colony).zonesIn(level)) {
                if (!zone.delegation().equals(FarmingContent.PLOT)) continue;
                ZoneKey key = new ZoneKey(zone.id(), level.dimension());
                present.add(key);
                ResourceLocation crop = zone.settings().choice(FarmingContent.CROP);
                Capacity cached = capacities.get(key);
                boolean same = cached != null && cached.cells().equals(zone.cells())
                    && java.util.Objects.equals(cached.crop(), crop);
                // Recount once per farm sweep, and only where every block it reads is loaded: an unloaded plot keeps
                // its last count, and one never counted is left out until it loads.
                if (!same || cached.sweep() != sweeps) {
                    Optional<Map<Item, Long>> counted = fullCapacity(level, zone, crop);
                    if (counted.isPresent()) {
                        cached = new Capacity(Set.copyOf(zone.cells()), crop, sweeps, counted.get());
                        capacities.put(key, cached);
                    } else if (!same) {
                        capacities.remove(key);
                        continue;
                    }
                }
                Long seeds = cached.seeds().get(seed);
                if (seeds != null) {
                    grown = true;
                    total += seeds;
                }
            }
        }
        capacities.keySet().retainAll(present);
        return grown ? java.util.OptionalLong.of(total) : java.util.OptionalLong.empty();
    }

    // Count every stand the plot lays out, whether bare, prepared, planted or grown: what is sown does not matter.
    private static Optional<Map<Item, Long>> fullCapacity(ServerLevel level, ZoneView zone, ResourceLocation chosen) {
        Optional<BlockPos> loaded = zone.cells().stream().filter(level::isLoaded).findFirst();
        if (loaded.isEmpty()) return Optional.empty();
        BlockPos anywhere = loaded.get();
        Optional<Crop> parsed = Crop.of(level, anywhere, chosen);
        if (parsed.isEmpty()) return Optional.of(Map.of());
        Crop crop = parsed.get();
        if (!zone.cells().stream().allMatch(cell -> Loaded.around(level, cell, crop.reach()))) return Optional.empty();
        Plot plot = Plot.of(zone.cells());
        Set<BlockPos> sown = new LinkedHashSet<>();
        Map<Item, Long> seeds = new LinkedHashMap<>();
        // A plot too small for a single stand still grows this seed: it keeps none rather than all.
        seeds.put(SeedReserves.canonical(crop.seed()), 0L);
        Map<Integer, Long> stands = new LinkedHashMap<>();
        for (BlockPos ground : zone.cells().stream().sorted(Field.SCAN_ORDER).toList()) {
            List<BlockPos> stand = plot.standAt(level, crop, ground);
            if (stand.isEmpty()) continue;
            if (crop.habit() instanceof Habit.Tree tree && stand.stream().anyMatch(cell ->
                    treeOccupied(tree, cell.above(), sown))) continue;
            stand.forEach(cell -> sown.add(cell.above()));
            seeds.merge(SeedReserves.canonical(crop.seed()), (long) stand.size(), Long::sum);
            stands.merge(stand.size(), 1L, Long::sum);
        }
        crop.behavior().ifPresent(behavior -> {
            Set<Item> catalogue = CropSeeds.catalogue(level, anywhere);
            stands.forEach((size, count) -> {
                for (var need : behavior.plantingMaterials(size)) {
                    catalogue.stream().filter(item -> Goods.matches(item.getDefaultInstance(), need.spec()))
                        .map(SeedReserves::canonical).distinct()
                        .forEach(item -> seeds.merge(item, count * need.count(), Long::sum));
                }
            });
        });
        return Optional.of(Map.copyOf(seeds));
    }

    private static boolean treeOccupied(Habit.Tree tree, BlockPos base, Set<BlockPos> sown) {
        for (BlockPos cell : BlockPos.betweenClosed(base.offset(-tree.radius(), 0, -tree.radius()),
                base.offset(tree.radius(), tree.height() - 1, tree.radius()))) {
            if (sown.contains(cell)) return true;
        }
        return false;
    }

    List<CropSeeds.Sowing> sowingPlans(ServerLevel level) {
        return fields.values().stream().flatMap(field -> field.sowingPlans(level).stream()).toList();
    }

    public List<Grown> goals(ColonyView view) {
        List<Grown> goals = new ArrayList<>();
        fields.forEach((key, field) -> {
            List<Grown> work = new ArrayList<>();
            field.chores().forEach(chores -> chores.goals(view.level(), work));
            for (Grown goal : work) {
                var ground = goal.nodes().getFirst().spec().site().where();
                var owner = zones.getOrDefault(key, List.of()).stream()
                    .filter(zone -> ground.in(view.level()) && zone.cells().contains(ground.block(view.level())))
                    .map(ZoneView::id).findFirst();
                goals.add(owner.map(goal::atFacility).orElse(goal));
            }
        });
        return goals;
    }

    private Optional<FieldKey> scan(ServerLevel level, ZoneView zone, long stamp) {
        Optional<BlockPos> anywhere = zone.cells().stream().filter(level::isLoaded).findFirst();
        if (anywhere.isEmpty()) {
            return Optional.empty();
        }
        ResourceLocation chosen = zone.settings().choice(FarmingContent.CROP);
        Optional<Crop> crop = Crop.of(level, anywhere.get(), chosen);
        if (crop.isEmpty()) {
            return Optional.empty();
        }
        if (crop.get().behavior().isPresent()) {
            List<Item> seeds = crop.get().behavior().get().seeds();
            Item preferred =
                seeds.stream()
                .filter(seed -> Fronts.of(colony).stocked(level.getServer(), ItemSpec.of(seed)) > 0)
                .findFirst()
                .orElse(seeds.getFirst());
            crop = Optional.of(crop.get().using(preferred));
        }
        Settings settings = zone.settings();
        ResourceLocation harvest = settings.choice(FarmingContent.HARVEST_MODE);
        if (harvest == null) harvest = HarvestMethods.PICK;
        crop = Optional.of(crop.get().harvesting(harvest));
        Tillage.Clearing clearing = new Tillage.Clearing(settings.flag(FarmingContent.CLEAR_GRASS.key()),
            settings.flag(FarmingContent.CLEAR_FLOWERS.key()));
        FieldKey plot = new FieldKey(level.dimension(), chosen, harvest, clearing);
        Field field = fields.get(plot);
        if (field == null) {
            field = new Field(crop.get(), clearing, WorldPos.of(level, anywhere.get()), sweep::nudge, made);
            fields.put(plot, field);
        }
        BonemealBudget budget = budgets.computeIfAbsent(zone.id(), ignored -> new BonemealBudget(sweep::nudge, made));
        budget.cap(settings.count(FarmingContent.BONE_MEAL_PER_DAY.key()));
        field.scan(level, zone, crop.get(), stamp, budget);
        return Optional.of(plot);
    }
}

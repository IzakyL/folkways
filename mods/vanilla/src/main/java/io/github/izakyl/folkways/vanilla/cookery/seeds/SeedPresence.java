package io.github.izakyl.folkways.vanilla.cookery.seeds;

import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.tag.TagMod;
import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.colony.api.Sweep;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.front.api.ZoneView;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.inventory.api.InventorySnapshot;
import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Hold;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.support.Leaves;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.Stand;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.compost.SeedBudget;
import io.github.izakyl.folkways.vanilla.cookery.KitchenBookings;
import io.github.izakyl.folkways.vanilla.cookery.gear.CookeryGear;
import io.github.izakyl.folkways.vanilla.farming.FarmingContent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Maintains one reserve per sowing purpose and obtains missing grass seeds through real native loot. */
public final class SeedPresence implements HoldingKind {
    public static final ResourceLocation ID = id("cookery_seeds");
    public static final ResourceLocation GRASS = id("seed_grass");
    public static final String RESTORE_GRASS = "restore_grass";
    private static final ResourceLocation KEEPING = id("keeping_seeds");
    private static final ResourceLocation GATHERING = id("gathering_seeds");
    private static final ResourceLocation RESTORING = id("restoring_grass");

    private final Colony colony;
    private final Function<ServerLevel, SeedBudget> budgets;
    private final BooleanSupplier enabled;
    private final Sweep sweep;
    private final KitchenBookings bookings = new KitchenBookings();
    private final Map<UUID, WorldPos> areas = new LinkedHashMap<>();
    private final Map<UUID, GrassIndex> grassIndexes = new LinkedHashMap<>();
    private final Map<UUID, Source> active = new LinkedHashMap<>();

    public SeedPresence(Colony colony, Function<ServerLevel, SeedBudget> budgets, BooleanSupplier enabled) {
        this.colony = colony;
        this.budgets = budgets;
        this.enabled = enabled;
        sweep = new Sweep(colony, ID, 40);
    }

    public SeedBudget budget(ServerLevel level) { return budgets.apply(level); }

    public boolean enabled() { return enabled.getAsBoolean(); }

    public void tick(MinecraftServer server) { sweep.tick(server, this::refresh, this::goals); }

    void refresh(MinecraftServer server) {
        Map<UUID, WorldPos> current = new LinkedHashMap<>();
        for (ColonyView view : colony.views(server)) {
            for (ZoneView zone : Fronts.of(colony).zonesIn(view.level())) {
                if (zone.delegation().equals(GRASS) && !zone.cells().isEmpty()) {
                    WorldPos anchor = zone.at(zone.cells().stream().min(BlockPos::compareTo).orElseThrow());
                    current.put(zone.id(), anchor);
                    indexFor(view.level(), zone);
                }
            }
        }
        grassIndexes.entrySet().removeIf(entry -> {
            if (current.containsKey(entry.getKey())) {
                return false;
            }
            entry.getValue().close();
            return true;
        });
        areas.forEach((zone, at) -> { if (!at.equals(current.get(zone))) { bookings.withdraw(at); } });
        current.values().forEach(bookings::admit);
        areas.clear();
        areas.putAll(current);
        active.entrySet().removeIf(entry -> !entry.getValue().anchor.equals(current.get(entry.getKey())));
    }

    public void closed(Closing why) {
        bookings.clear();
        areas.clear();
        active.clear();
        grassIndexes.values().forEach(GrassIndex::close);
        grassIndexes.clear();
    }

    private GrassIndex indexFor(ServerLevel level, ZoneView zone) {
        GrassIndex index = grassIndexes.get(zone.id());
        if (index == null || index.level != level || !index.ground.equals(zone.cells())) {
            if (index != null) {
                index.close();
            }
            index = new GrassIndex(level, zone.cells());
            grassIndexes.put(zone.id(), index);
        }
        return index;
    }

    private List<Body> farmers(ColonyView view) {
        return view.residents().stream().map(resident -> view.level().getEntity(resident.id()))
            .filter(java.util.Objects::nonNull)
            .flatMap(entity -> Bodies.of(entity).stream()).filter(body ->
                CookeryGear.permitsSeeds(colony, body)
                && (body.mob().getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                    || body.mob().getItemBySlot(EquipmentSlot.HEAD).is(TagMod.STRAW_HAT)
                        && CookeryGear.allowed(colony,
                            body.mob().getItemBySlot(EquipmentSlot.HEAD)))).toList();
    }

    public List<Grown> goals(ColonyView view) {
        if (!enabled.getAsBoolean()) { return List.of(); }
        List<Body> farmers = farmers(view);
        if (farmers.isEmpty()) { return List.of(); }
        ServerLevel level = view.level();
        List<SeedBudget.Reserve> reserves = budgets.apply(level).reserves();
        List<Grown> goals = new ArrayList<>();
        List<WorldPos> stores = colony.storesIn(level.dimension());
        if (!stores.isEmpty()) {
            WorldPos at = stores.getFirst();
            var observed = colony.inventory().snapshot().store(at);
            if (observed.isEmpty() || observed.get().approach().state() != InventorySnapshot.State.OBSERVED) {
                colony.inventory().ensureObserved(Stash.at(at));
            }
            colony.inventory().snapshot().store(at)
                .filter(store -> store.approach().state() == InventorySnapshot.State.OBSERVED)
                .flatMap(store -> Stances.of(store.approach().stands().stream().map(Stand::cell).toList()))
                .ifPresent(stances -> {
                    for (SeedBudget.Reserve reserve : reserves) {
                        if (reserve.missing() > 0) { goals.add(Grown.of(new Keep(at, stances, reserve))); }
                    }
                });
        }
        if (reserves.stream().noneMatch(reserve -> reserve.missing() > 0
                && reserve.alternatives().stream().anyMatch(grassSeeds()::contains))) { return goals; }
        for (ZoneView zone : Fronts.of(colony).zonesIn(level)) {
            if (!zone.delegation().equals(GRASS) || !areas.containsKey(zone.id())) { continue; }
            Source running = active.get(zone.id());
            if (running != null && running.ground.in(level) && running.refusal(level).isEmpty()
                    && farmers.stream().anyMatch(farmer -> farmer.id().equals(running.worker))) {
                // Asking withdraws omitted goals. Keep the adopted turn wanted while its resident walks,
                // without admitting a second source through this zone's exclusive booking.
                goals.add(Grown.of(running));
                continue;
            }
            if (!bookings.free(areas.get(zone.id()))) { continue; }
            Optional<BlockPos> grass = indexFor(level, zone).first();
            if (grass.isPresent()) {
                offer(goals, level, zone, grass.get(), farmers.getFirst(), false);
            } else if (zone.settings().flag(RESTORE_GRASS)) {
                zone.cells().stream().filter(ground -> level.isLoaded(ground.above())
                        && level.getBlockState(ground.above()).isAir())
                    .sorted(Comparator.comparingDouble(ground -> ground.distSqr(zone.cells().iterator().next())))
                    .filter(ground -> GrassSources.safeRestore(level, ground, zone.cells())).findFirst()
                    .ifPresent(ground -> offer(goals, level, zone, ground, farmers.getFirst(), true));
            }
        }
        return goals;
    }

    private void offer(List<Grown> goals, ServerLevel level, ZoneView zone, BlockPos ground, Body farmer,
            boolean restore) {
        Stances.of(level, Reach.workableCells(level, ground.above())).ifPresent(stances ->
            goals.add(Grown.of(new Source(zone.id(), zone.at(ground), stances, farmer.id(), restore))));
    }

    private Optional<ZoneView> zone(ServerLevel level, UUID id) {
        return Fronts.of(colony).zonesIn(level).stream()
            .filter(zone -> zone.id().equals(id) && zone.delegation().equals(GRASS))
            .map(ZoneView.class::cast).findFirst();
    }

    @Override
    public List<Line> lines(Held held, ColonyView view) {
        ZoneView zone = held.zone().orElse(null);
        if (zone == null || !zone.delegation().equals(GRASS)) {
            return List.of();
        }
        String status = "ready";
        if (!budgets.apply(view.level()).complete()) {
            status = "unknown_inventory";
        } else if (farmers(view).isEmpty()) {
            status = "need_hat";
        } else if (budgets.apply(view.level()).reserves().stream().anyMatch(reserve -> reserve.missing() > 0
                && reserve.alternatives().stream().anyMatch(grassSeeds()::contains))) {
            if (zone.cells().stream().noneMatch(ground -> view.level().isLoaded(ground.above())
                    && view.level().getBlockState(ground.above()).is(Blocks.SHORT_GRASS))) {
                if (!zone.settings().flag(RESTORE_GRASS)) {
                    status = "need_grass";
                } else if (zone.cells().stream()
                    .noneMatch(ground -> GrassSources.safeRestore(view.level(), ground, zone.cells()))) {
                    status = "need_growth_space";
                } else {
                    status = Fronts.of(colony).stocked(view.level().getServer(), ItemSpec.of(Items.BONE_MEAL)) == 0
                        ? "need_bonemeal" : "restoring";
                }
            } else {
                status = "gathering";
            }
        }
        return List.of(Line.text(Component.translatable("folkways.page.cookery.seeds." + status)));
    }

    private final class Keep implements Node {
        private final NodeSpec spec;

        Keep(WorldPos at, Stances stances, SeedBudget.Reserve reserve) {
            spec = NodeSpec.of(named("keep/" + colony.id() + "/" + at.realm() + "/"
                + BuiltInRegistries.ITEM.getKey(reserve.alternatives().getFirst())), ID,
                new WorkSite.AtBlock(at), stances, Workload.Once.of(1))
                .vocation(FarmingContent.trade()).needs(new Need(reserve.goods(), reserve.count(), true))
                .leaves(List.of(new Amount(reserve.goods(), reserve.count()))).doing(KEEPING).done();
        }

        public NodeSpec spec() { return spec; }

        public Outcome commit(ServerLevel level, Worker who) {
            return new Outcome.Done(List.of(), List.of(), Optional.empty(), who.supplied());
        }
    }

    private final class Source implements CookeryGear.SeedGathering {
        private final UUID zone;
        private final WorldPos ground;
        private final UUID worker;
        private final boolean restore;
        private final WorldPos anchor;
        private final long generation;
        private final Hold hold;
        private final NodeSpec spec;

        Source(UUID zone, WorldPos ground, Stances stances, UUID worker, boolean restore) {
            this.zone = zone;
            this.ground = ground;
            this.worker = worker;
            this.restore = restore;
            anchor = areas.get(zone);
            generation = bookings.generation(anchor);
            UUID id = named((restore ? "restore/" : "gather/") + colony.id() + "/" + zone + "/" + ground);
            hold = bookings.hold(anchor, id);
            spec =
                NodeSpec.of(id, ID, new WorkSite.AtBlock(ground), stances, Workload.Once.of(10))
                .vocation(FarmingContent.trade())
                .gesture(WorkGesture.SWING)
                .leaves(Leaves.room(4))
                .needs(restore ? List.of(new Need(ItemSpec.of(Items.BONE_MEAL), 1, true)) : List.of())
                .doing(restore ? RESTORING : GATHERING)
                .done();
        }

        public NodeSpec spec() { return spec; }

        public boolean gathersGrass() { return !restore; }

        public Optional<UUID> worker() { return Optional.of(worker); }

        public Optional<RefusalKind> planned(ServerLevel level) {
            Optional<RefusalKind> refused = hold.take();
            if (refused.isEmpty()) { active.put(zone, this); }
            return refused;
        }

        public Readiness readiness(ServerLevel level) { return Readiness.of(ground.in(level) && bookings.first(anchor, id())); }

        public Optional<RefusalKind> refusal(ServerLevel level) {
            return bookings.cancelled(anchor, id(), generation) || zone(level, zone)
                    .filter(marked -> !restore || marked.settings().flag(RESTORE_GRASS)).isEmpty()
                ? Optional.of(SeedRefusal.AREA_CHANGED) : Optional.empty();
        }

        public void ended(ServerLevel level, Ending how) {
            active.remove(zone, this); hold.release(how); sweep.nudge();
        }

        public Outcome commit(ServerLevel level, Worker who) {
            Optional<ZoneView> marked = zone(level, zone);
            if (!enabled.getAsBoolean() || marked.isEmpty() || !ground.in(level)
                    || restore && !marked.get().settings().flag(RESTORE_GRASS)
                    || bookings.cancelled(anchor, id(), generation) || !bookings.first(anchor, id())
                    || !who.body().getUUID().equals(worker)
                    || Bodies.of(who.body())
                        .filter(body -> CookeryGear.permitsSeeds(colony, body)).isEmpty()) {
                return Outcome.failed(SeedRefusal.AREA_CHANGED);
            }
            if (budgets.apply(level).reserves().stream().noneMatch(reserve -> reserve.missing() > 0
                    && reserve.alternatives().stream().anyMatch(grassSeeds()::contains))) {
                return new Outcome.Done(List.of(), List.of(), Optional.empty(), who.supplied());
            }
            BlockPos cell = ground.block(level);
            if (!marked.get().cells().contains(cell)) {
                return Outcome.failed(SeedRefusal.AREA_CHANGED);
            }
            if (!restore && !who.body().getItemBySlot(EquipmentSlot.HEAD).is(TagMod.STRAW_HAT)) {
                return Outcome.failed(SeedRefusal.NO_STRAW_HAT);
            }
            return restore ? GrassSources.restore(level, who, cell, marked.get().cells())
                : GrassSources.gather(level, who, cell.above(), marked.get().cells());
        }
    }

    private static Set<Item> grassSeeds() {
        return Set.of(Items.WHEAT_SEEDS, Items.BEETROOT_SEEDS, Items.PUMPKIN_SEEDS, Items.MELON_SEEDS,
            ModItems.TOMATO_SEED.get(), ModItems.CHILI_SEED.get(), ModItems.WILD_RICE_SEED.get(),
            ModItems.LETTUCE_SEED.get(), ModItems.TEA_SEED.get());
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("folkways_vanilla", path); }

    private static UUID named(String text) {
        return UUID.nameUUIDFromBytes(("folkways_cookery:seeds/" + text).getBytes(StandardCharsets.UTF_8));
    }
}

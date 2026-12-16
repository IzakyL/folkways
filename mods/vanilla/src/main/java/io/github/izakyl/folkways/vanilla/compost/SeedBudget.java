package io.github.izakyl.folkways.vanilla.compost;

import io.github.izakyl.folkways.core.facility.api.control.PortReader.Entry;
import io.github.izakyl.folkways.core.facility.api.control.SlotSnapshot;
import io.github.izakyl.folkways.core.inventory.api.StoreReadings;
import java.util.AbstractList;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Seed allocations over published planning observations and fresh execution tallies. */
public final class SeedBudget {
    public record Location(Optional<WorldPos> store, Optional<UUID> resident) {
        public static final Location UNKNOWN = new Location(Optional.empty(), Optional.empty());
        public Location {
            Objects.requireNonNull(store);
            Objects.requireNonNull(resident);
            if (store.isPresent() && resident.isPresent()) {
                throw new IllegalArgumentException("two physical locations");
            }
        }

        public static Location store(WorldPos at) { return new Location(Optional.of(at), Optional.empty()); }

        public static Location pack(UUID resident) { return new Location(Optional.empty(), Optional.of(resident)); }
    }

    // Views of the same physical container (including the two halves of a double chest) share one identity.
    public record Stock(String identity, Location at, List<ItemStack> stacks, List<Entry> entries) {
        public Stock(String identity, Location at, List<ItemStack> stacks) {
            this(identity, at, stacks, stacks.stream().filter(stack -> !stack.isEmpty())
                .map(stack -> new Entry(stack, stack.getCount())).toList());
        }

        public static Stock reading(String identity, Location at, List<Entry> entries) {
            return new Stock(identity, at, new EntryStacks(entries), entries);
        }

        public Stock {
            Objects.requireNonNull(identity);
            Objects.requireNonNull(at);
            if (!(stacks instanceof EntryStacks)) {
                stacks = stacks.stream().map(ItemStack::copy).toList();
            }
            entries = List.copyOf(entries);
        }
    }

    private static final class EntryStacks extends AbstractList<ItemStack> {

        private final List<SlotSnapshot> slots;

        EntryStacks(List<Entry> entries) {
            slots = StoreReadings.synthetic(entries);
        }

        @Override
        public int size() {
            return slots.size();
        }

        @Override
        public ItemStack get(int index) {
            return slots.get(index).stackCopy();
        }
    }

    public record Claim(UUID node, Location at, ItemSpec goods, long count) {
        public Claim {
            Objects.requireNonNull(node);
            Objects.requireNonNull(at);
            Objects.requireNonNull(goods);
            if (count < 0) { throw new IllegalArgumentException("negative claim"); }
        }
    }

    // Only outstanding demands not already represented by claims belong here: e.g. unplanned sowing cells.
    public record FutureNeed(String identity, ItemSpec goods, long count) {
        public FutureNeed {
            Objects.requireNonNull(identity);
            Objects.requireNonNull(goods);
            if (count < 0) { throw new IllegalArgumentException("negative future need"); }
        }
    }

    public record StockTarget(String identity, ItemSpec goods, long count) {
        public StockTarget {
            Objects.requireNonNull(identity);
            Objects.requireNonNull(goods);
            if (count < 0) { throw new IllegalArgumentException("negative stock target"); }
        }
    }

    public record Snapshot(List<Stock> stock, List<Claim> claims, List<FutureNeed> future,
                           Map<Item, Long> maintainTargets, List<StockTarget> targets, boolean complete) {
        public Snapshot(List<Stock> stock, List<Claim> claims, List<FutureNeed> future,
                Map<Item, Long> maintainTargets) {
            this(stock, claims, future, maintainTargets, List.of(), true);
        }

        public Snapshot {
            stock = List.copyOf(stock);
            claims = List.copyOf(claims);
            future = List.copyOf(future);
            maintainTargets = Map.copyOf(maintainTargets);
            targets = List.copyOf(targets);
            if (maintainTargets.values().stream().anyMatch(count -> count < 0)) {
                throw new IllegalArgumentException("negative maintain target");
            }
        }
    }

    public record Tally(long physical, long committed, long retained, long compostable) {
    }

    private static final Tally NOTHING = new Tally(0, 0, 0, 0);

    /** Read-only results for one synchronous planning call; never retained by an executing node. */
    public static final class Planning {
        private final boolean complete;
        private final Map<Item, Tally> tallies;
        private Planning(boolean complete, Map<Item, Tally> tallies) {
            this.complete = complete;
            this.tallies = Map.copyOf(tallies);
        }

        public boolean complete() { return complete; }

        public Tally tally(Item seed) { return tallies.getOrDefault(seed, NOTHING); }
    }

    private final Supplier<Snapshot> snapshots;
    private Snapshot previous;
    private Set<Item> previousSeeds;
    private Map<List<Item>, Long> previousMinimums;
    private Set<Item> previousWhole;
    private Planning previousPlanning;
    private final Supplier<Set<Item>> seeds;
    private final ToIntFunction<Item> retained;
    private final java.util.function.Predicate<Item> whole;

    public SeedBudget(Supplier<Snapshot> snapshots, Supplier<Set<Item>> seeds) {
        this(snapshots, seeds, item -> item.getDefaultInstance().getMaxStackSize());
    }

    public SeedBudget(Supplier<Snapshot> snapshots, Supplier<Set<Item>> seeds, ToIntFunction<Item> retained) {
        this(snapshots, seeds, retained, item -> false);
    }

    /**
     * {@code retained} is the stock each kind should retain; a kind {@code whole}
     * keeps is never composted at all, whatever that stock.
     */
    public SeedBudget(Supplier<Snapshot> snapshots, Supplier<Set<Item>> seeds, ToIntFunction<Item> retained,
            java.util.function.Predicate<Item> whole) {
        this.snapshots = Objects.requireNonNull(snapshots);
        this.seeds = Objects.requireNonNull(seeds);
        this.retained = Objects.requireNonNull(retained);
        this.whole = Objects.requireNonNull(whole);
    }

    private long reserve(List<Item> alternatives) {
        return alternatives.stream().mapToLong(item -> Math.max(0, retained.applyAsInt(item))).max().orElse(0);
    }

    public Tally tally(Item seed) { return planning().tally(seed); }

    public boolean complete() { return snapshots.get().complete(); }

    public Planning planning() { return planning(snapshots.get()); }

    private Planning planning(Snapshot snapshot) {
        Set<Item> known = new LinkedHashSet<>(seeds.get());
        List<List<Item>> purposes = purposes(known);
        Map<List<Item>, Long> minimums = minimums(purposes);
        Set<Item> kept = new LinkedHashSet<>();
        known.stream().filter(whole).forEach(kept::add);
        if (previous == snapshot && known.equals(previousSeeds) && minimums.equals(previousMinimums)
                && kept.equals(previousWhole)) {
            return previousPlanning;
        }
        Planning result = new Planning(snapshot.complete(),
            measure(snapshot, known, purposes, minimums, kept));
        previousWhole = Set.copyOf(kept);
        previous = snapshot;
        previousSeeds = Set.copyOf(known);
        previousMinimums = Map.copyOf(minimums);
        previousPlanning = result;
        return result;
    }

    private Map<Item, Tally> measure(Snapshot snapshot, Set<Item> known, List<List<Item>> purposes,
            Map<List<Item>, Long> minimums, Set<Item> whole) {
        Map<String, Stock> distinct = new LinkedHashMap<>();
        snapshot.stock().forEach(stock -> distinct.putIfAbsent(stock.identity(), stock));
        List<Unit> units = new ArrayList<>();
        distinct.values().forEach(stock -> stock.entries()
            .forEach(entry -> units.add(new Unit(stock.at(), entry.prototype(), entry.count()))));
        Map<ItemSpec, Long> physical = new LinkedHashMap<>();
        units.forEach(unit -> physical.merge(Goods.specOf(unit.stack), unit.free, Long::sum));
        record ClaimKey(UUID node, Location at, ItemSpec goods) { }
        Map<ClaimKey, Long> claims = new LinkedHashMap<>();
        for (Claim claim : snapshot.claims()) {
            claims.merge(new ClaimKey(claim.node(), claim.at(), claim.goods()), claim.count(), Math::max);
        }
        // Bound claims consume only goods still present at their physical location. A store draw and its
        // later pack transit never create two stocks; unknown claims conservatively consume remaining units.
        claims.forEach((key, count) -> {
            if (!key.at().equals(Location.UNKNOWN)) { allocate(units, key.at(), key.goods(), count); }
        });
        claims.forEach((key, count) -> {
            if (key.at().equals(Location.UNKNOWN)) { allocate(units, Location.UNKNOWN, key.goods(), count); }
        });
        Map<String, FutureNeed> future = new LinkedHashMap<>();
        for (FutureNeed need : snapshot.future()) {
            FutureNeed old = future.get(need.identity());
            if (old == null || need.count() > old.count()) { future.put(need.identity(), need); }
        }
        future.values().forEach(need -> allocate(units, Location.UNKNOWN, need.goods(), need.count()));
        Map<ItemSpec, Long> available = new LinkedHashMap<>();
        units.forEach(unit -> available.merge(Goods.specOf(unit.stack), unit.free, Long::sum));
        Map<ItemSpec, Long> baseline = new LinkedHashMap<>();
        for (List<Item> purpose : purposes) {
            long left = minimums.get(purpose);
            for (Item alternative : purpose) {
                for (Map.Entry<ItemSpec, Long> entry : available.entrySet()) {
                    if (!Goods.overlap(entry.getKey(), ItemSpec.of(alternative))) {
                        continue;
                    }
                    long kept = Math.min(left, entry.getValue());
                    baseline.put(entry.getKey(), kept);
                    left -= kept;
                }
            }
        }
        Map<String, StockTarget> targets = new LinkedHashMap<>();
        snapshot.targets().forEach(target -> targets.merge(target.identity(), target,
            (before, next) -> before.count() >= next.count() ? before : next));
        snapshot.maintainTargets()
            .forEach(
            (item, count) ->
                targets.put("item/" + item, new StockTarget("item/" + item, ItemSpec.of(item), count)));
        Map<ItemSpec, Long> ordered = new LinkedHashMap<>();
        for (StockTarget target : targets.values()) {
            long left = target.count();
            // Explicit stock targets first reuse the purpose reserve. Different target boxes still
            // allocate distinct units, and a tag/anyOf target protects its total only once.
            for (int pass = 0; pass < 2 && left > 0; pass++) {
                for (Map.Entry<ItemSpec, Long> entry : available.entrySet()) {
                    if (!Goods.overlap(entry.getKey(), target.goods())) {
                        continue;
                    }
                    long limit = pass == 0 ? baseline.getOrDefault(entry.getKey(), 0L) : entry.getValue();
                    long room = Math.max(0, limit - ordered.getOrDefault(entry.getKey(), 0L));
                    long take = Math.min(room, left);
                    ordered.merge(entry.getKey(), take, Long::sum);
                    left -= take;
                    if (left == 0) { break; }
                }
            }
        }
        Map<Item, Tally> tallies = new LinkedHashMap<>();
        for (Item seed : known) {
            ItemSpec wanted = ItemSpec.of(seed);
            long total =
                physical.entrySet().stream()
                .filter(entry -> Goods.overlap(entry.getKey(), wanted))
                .mapToLong(Map.Entry::getValue)
                .sum();
            long free =
                available.entrySet().stream()
                .filter(entry -> Goods.overlap(entry.getKey(), wanted))
                .mapToLong(Map.Entry::getValue)
                .sum();
            long retained = whole.contains(seed) ? free :
                available.keySet().stream()
                .filter(spec -> Goods.overlap(spec, wanted))
                .mapToLong(
                spec -> Math.max(baseline.getOrDefault(spec, 0L), ordered.getOrDefault(spec, 0L)))
                .sum();
            tallies.put(seed, new Tally(total, total - free, retained,
                snapshot.complete() ? Math.max(0, free - retained) : 0));
        }
        return tallies;
    }

    private Map<List<Item>, Long> minimums(List<List<Item>> purposes) {
        Map<List<Item>, Long> minimums = new LinkedHashMap<>();
        purposes.forEach(purpose -> minimums.put(purpose, reserve(purpose)));
        return minimums;
    }

    private static List<List<Item>> purposes(Set<Item> seeds) {
        return SeedReserves.purposes(seeds);
    }

    private static void allocate(List<Unit> units, Location where, ItemSpec goods, long count) {
        long left = count;
        for (Unit unit : units) {
            if (left == 0) { break; }
            if ((!where.equals(Location.UNKNOWN) && !where.equals(unit.at)) || !Goods.matches(unit.stack, goods)) {
                continue;
            }
            long taken = Math.min(unit.free, left);
            unit.free -= taken;
            left -= taken;
        }
    }

    private static final class Unit {
        final Location at;
        final ItemStack stack;
        long free;

        Unit(Location at, ItemStack stack, long count) {
            this.at = at;
            this.stack = stack;
            free = count;
        }
    }
}

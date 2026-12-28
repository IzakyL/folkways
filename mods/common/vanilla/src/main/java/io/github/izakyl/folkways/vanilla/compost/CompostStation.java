package io.github.izakyl.folkways.vanilla.compost;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.item.api.ItemDrops;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Hold;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.support.Leaves;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.farming.FarmPlatform;
import io.github.izakyl.folkways.vanilla.farming.FarmingContent;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;

/** Fills native composters in average-cost batches, using only a fresh surplus seed allowance. */
public final class CompostStation {
    private final Function<UUID, Optional<SeedBudget>> budgets;
    private final Supplier<Set<Item>> seeds;
    private final Predicate<UUID> enabled;
    private record Site(UUID colony, WorldPos at) { }
    private enum Supply { WAITING, BUSY, NONE, AVAILABLE }

    private final Map<Site, Supply> supply = new LinkedHashMap<>();
    private final Map<Site, Work> active = new LinkedHashMap<>();

    public CompostStation(Function<UUID, Optional<SeedBudget>> budgets, Supplier<Set<Item>> seeds) {
        this(budgets, seeds, ignored -> true);
    }

    public CompostStation(Function<UUID, Optional<SeedBudget>> budgets, Supplier<Set<Item>> seeds, Predicate<UUID> enabled) {
        this.budgets = budgets;
        this.seeds = seeds;
        this.enabled = enabled;
    }

    // A batch is local to one goals call. It is lazy: adopted work, mature output and disabled
    // stations do not read the colony's inventory or seed catalogue at all.
    final class Planning {
        private final UUID colony;
        private Optional<SeedBudget> source;
        private List<Item> items;
        private SeedBudget.Planning allowance;

        private Planning(UUID colony) { this.colony = colony; }
        private Optional<SeedBudget> source() {
            if (source == null) source = budgets.apply(colony);
            return source;
        }
        private List<Item> items() {
            if (items == null) items = seeds.get().stream().filter(SeedSupport::tagged)
                .sorted(Comparator.comparing(item -> BuiltInRegistries.ITEM.getKey(item).toString())).toList();
            return items;
        }
        private SeedBudget.Planning allowance() {
            if (allowance == null) allowance = source().orElseThrow().planning();
            return allowance;
        }
    }

    Planning planning(UUID colony) { return new Planning(colony); }

    // Vanilla always accepts the first item in an empty composter. Remaining layers take
    // 1 / chance items on average; round the entire remaining batch up to whole items.
    public static int averageInputs(ItemStack stack, int fill) {
        float chance = FarmPlatform.compostChance(stack);
        if (!Float.isFinite(chance) || chance <= 0 || fill < 0 || fill >= 7) return 0;
        double probability = Math.min(1.0, chance);
        double expected = fill == 0 ? 1 + 6 / probability : (7 - fill) / probability;
        return (int) Math.min(Integer.MAX_VALUE, Math.ceil(expected));
    }

    public boolean matches(BlockState state) { return state.is(Blocks.COMPOSTER); }

    public List<Grown> recovery(UUID colony, ServerLevel level, WorldPos at, Stances stances,
            CompostBookings bookings, Runnable changed) {
        return recovery(colony, level, at, stances, bookings, changed, planning(colony));
    }

    List<Grown> recovery(UUID colony, ServerLevel level, WorldPos at, Stances stances,
            CompostBookings bookings, Runnable changed, Planning planning) {
        if (!planning.colony.equals(colony)) throw new IllegalArgumentException("another colony's compost planning");
        BlockState state = level.getBlockState(at.block(level));
        if (!matches(state)) return List.of();
        Site site = new Site(colony, at);
        List<Grown> running = activeRecovery(colony, level, at, bookings);
        if (!running.isEmpty()) return running;
        if (!bookings.free(at)) {
            supply.put(site, Supply.BUSY);
            return List.of();
        }
        int fill = state.getValue(ComposterBlock.LEVEL);
        if (fill == 8) return List.of(Grown.of(new Work(site, stances, bookings, changed, Optional.empty(), 0)));
        if (fill >= 7 || !enabled.test(colony)) return List.of();
        if (planning.source().isEmpty() || !planning.allowance().complete()) {
            supply.put(site, Supply.WAITING);
            return List.of();
        }
        Optional<Item> chosen = planning.items().stream()
            .filter(item -> averageInputs(item.getDefaultInstance(), fill) > 0
                && planning.allowance().tally(item).compostable() >= averageInputs(item.getDefaultInstance(), fill))
            .findFirst();
        supply.put(site, chosen.isPresent() ? Supply.AVAILABLE : Supply.NONE);
        return chosen.map(item -> List.of(Grown.of(new Work(site, stances, bookings, changed,
            Optional.of(item), averageInputs(item.getDefaultInstance(), fill))))).orElseGet(List::of);
    }

    public List<Grown> activeRecovery(UUID colony, ServerLevel level, WorldPos at, CompostBookings bookings) {
        Work running = active.get(new Site(colony, at));
        return running != null && running.bookings == bookings && !bookings.cancelled(at, running.id(), running.generation)
            ? List.of(Grown.of(running)) : List.of();
    }

    public void release(UUID colony, ServerLevel level, WorldPos at) {
        supply.remove(new Site(colony, at));
        Work work = active.remove(new Site(colony, at));
        if (work != null) work.hold.release(Ending.REVOKED);
    }

    public void stop(UUID colony, Closing why) {
        supply.keySet().removeIf(site -> site.colony().equals(colony));
        for (Site site : List.copyOf(active.keySet())) {
            if (site.colony().equals(colony)) {
                Work work = active.remove(site);
                work.hold.release(Ending.REVOKED);
            }
        }
    }

    public Component status(UUID colony, ServerLevel level, WorldPos at) {
        if (!at.in(level) || !level.isLoaded(at.block(level))) return Component.empty();
        BlockState state = level.getBlockState(at.block(level));
        if (!matches(state)) return Component.empty();
        Site site = new Site(colony, at);
        int fill = state.getValue(ComposterBlock.LEVEL);
        String status;
        if (fill == 8) status = "ready";
        else if (fill == 7) status = "maturing";
        else if (!enabled.test(colony)) status = "disabled";
        else if (active.containsKey(site)) status = "active";
        else status = switch (supply.getOrDefault(site, Supply.WAITING)) {
            case WAITING -> "observing";
            case BUSY -> "busy";
            case NONE -> "idle";
            case AVAILABLE -> "available";
        };
        return Component.translatable("folkways.compost.status." + status);
    }

    private final class Work implements Node {
        private final Site site;
        private final NodeSpec spec;
        private final WorldPos at;
        private final CompostBookings bookings;
        private final Hold hold;
        private final long generation;
        private final Runnable changed;
        private final Optional<Item> seed;
        private final int inputs;

        Work(Site site, Stances stances, CompostBookings bookings, Runnable changed,
                Optional<Item> seed, int inputs) {
            this.site = site;
            this.at = site.at();
            this.bookings = bookings;
            this.changed = changed;
            this.seed = seed;
            this.inputs = inputs;
            UUID id = UUID.nameUUIDFromBytes(("folkways_vanilla:compost/" + at + "/"
                + seed.map(item -> BuiltInRegistries.ITEM.getKey(item).toString()).orElse("collect"))
                .getBytes(StandardCharsets.UTF_8));
            generation = bookings.generation(at);
            hold = bookings.hold(at, id);
            spec =
                NodeSpec.of(id, CompostContent.ID, new WorkSite.AtBlock(at), stances, Workload.Once.of(10))
                .vocation(FarmingContent.trade())
                .gesture(WorkGesture.SWING).focus(at.cell())
                .leaves(Leaves.room(1))
                .needs(
                seed.map(item -> List.of(new Need(ItemSpec.of(item), inputs, true)))
                .orElseGet(List::of))
                .doing(
                PlatformIds.of(
                "folkways_vanilla", "composting"))
                .done();
        }

        public NodeSpec spec() { return spec; }
        public Optional<io.github.izakyl.folkways.core.resident.api.RefusalKind> planned(ServerLevel level) {
            var refused = hold.take();
            if (refused.isEmpty()) active.put(site, this);
            return refused;
        }
        public Readiness readiness(ServerLevel level) { return Readiness.of(bookings.first(at, id())); }
        public Optional<io.github.izakyl.folkways.core.resident.api.RefusalKind> refusal(ServerLevel level) {
            return bookings.cancelled(at, id(), generation) ? Optional.of(CompostRefusal.STATION_CHANGED) : Optional.empty();
        }
        public void ended(ServerLevel level, Ending how) { active.remove(site, this); hold.release(how); nudge(); }

        public Outcome commit(ServerLevel level, Worker who) {
            if (!at.in(level) || bookings.cancelled(at, id(), generation) || !bookings.first(at, id())
                    || io.github.izakyl.folkways.core.resident.api.Bodies.of(who.body())
                        .filter(body -> body.licences().of(FarmingContent.trade()).isPresent()).isEmpty()) {
                return Outcome.failed(CompostRefusal.STATION_CHANGED);
            }
            BlockState before = level.getBlockState(at.block(level));
            if (!before.is(Blocks.COMPOSTER)) return Outcome.failed(CompostRefusal.NOT_A_STATION);
            if (seed.isEmpty()) return collect(level, who, before);
            if (before.getValue(ComposterBlock.LEVEL) >= 7) return Outcome.failed(CompostRefusal.STATION_CHANGED);
            List<ItemStack> supplied = who.supplied().stream().map(ItemStack::copy).toList();
            int required = averageInputs(seed.get().getDefaultInstance(), before.getValue(ComposterBlock.LEVEL));
            long provided = supplied.stream().filter(stack -> stack.is(seed.get())).mapToLong(ItemStack::getCount).sum();
            if (!enabled.test(site.colony()) || !SeedSupport.tagged(seed.get()) || provided != inputs || required <= 0 || required > inputs) {
                return new Outcome.Done(List.of(), List.of(), Optional.empty(), supplied);
            }
            BlockState filled = before.setValue(ComposterBlock.LEVEL, 7);
            try {
                // Schedule before notifying neighbors so a notification failure cannot strand a
                // committed level-seven batch without its normal native maturity tick.
                level.scheduleTick(at.block(level), Blocks.COMPOSTER, 20);
                if (!level.setBlock(at.block(level), filled, Block.UPDATE_ALL)) {
                    return new Outcome.Done(List.of(), List.of(), Optional.empty(), supplied);
                }
                level.gameEvent(GameEvent.BLOCK_CHANGE, at.block(level), GameEvent.Context.of(who.body(), filled));
                level.levelEvent(1500, at.block(level), 1);
            } catch (RuntimeException | LinkageError broken) {
                if (!level.getBlockState(at.block(level)).equals(filled)) throw broken;
                org.slf4j.LoggerFactory.getLogger("folkways-compost")
                    .warn("composter {} filled its batch before notification failed", at, broken);
            }
            int left = required;
            for (ItemStack stack : supplied) {
                if (!stack.is(seed.get())) continue;
                int taken = Math.min(left, stack.getCount());
                stack.shrink(taken);
                left -= taken;
            }
            nudge();
            return new Outcome.Done(List.of(), List.of(), Optional.empty(), supplied.stream().filter(stack -> !stack.isEmpty()).toList());
        }

        private void nudge() {
            try { changed.run(); } catch (RuntimeException | LinkageError broken) {
                org.slf4j.LoggerFactory.getLogger("folkways-compost").warn("compost refresh failed after settlement", broken);
            }
        }

        private Outcome collect(ServerLevel level, Worker who, BlockState before) {
            if (before.getValue(ComposterBlock.LEVEL) != 8) return Outcome.failed(CompostRefusal.STATION_CHANGED);
            List<ItemStack> items;
            try {
                List<AABB> bounds = new java.util.ArrayList<>();
                bounds.add(new AABB(at.block(level)).inflate(1.5));
                WorldSpaces.world(level, at).ifPresent(world -> bounds.add(new AABB(world, world).inflate(1.5)));
                bounds.add(who.body().getBoundingBox().inflate(1.5));
                items = ItemDrops.capture(level, bounds,
                    () -> ComposterBlock.extractProduce(who.body(), before, level, at.block(level))).items();
            } catch (ItemDrops.CaptureFailure broken) {
                // extractProduce spawns before emptying. Captured output is deliverable only once the
                // real composter was emptied; otherwise discarding it leaves the original batch intact.
                if (level.getBlockState(at.block(level)).equals(before)) throw broken;
                items = broken.items();
                org.slf4j.LoggerFactory.getLogger("folkways-compost")
                    .warn("composter {} emptied before notification failed", at, broken.getCause());
            }
            nudge();
            return new Outcome.Done(List.of(), items, Optional.empty());
        }
    }
}

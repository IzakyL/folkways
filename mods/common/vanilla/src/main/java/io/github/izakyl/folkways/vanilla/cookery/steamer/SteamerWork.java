package io.github.izakyl.folkways.vanilla.cookery.steamer;

import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.SteamerBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes;
import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.facility.api.ProcessHolding;
import io.github.izakyl.folkways.core.facility.api.ProcessLoop;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemDrops;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.Hold;
import io.github.izakyl.folkways.core.work.api.HoldingContext;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.work.api.WorkAction;
import io.github.izakyl.folkways.core.work.api.WorkEffort;
import io.github.izakyl.folkways.core.work.api.WorkHolding;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.support.Leaves;
import io.github.izakyl.folkways.core.world.api.BlockEntityData;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.vanilla.cookery.CookeryContent;
import io.github.izakyl.folkways.vanilla.cookery.CookeryRefusal;
import io.github.izakyl.folkways.vanilla.cookery.KitchenBookings;
import io.github.izakyl.folkways.vanilla.cookery.KitchenClosure;
import io.github.izakyl.folkways.vanilla.cookery.KitchenDelivery;
import io.github.izakyl.folkways.vanilla.cookery.KitchenRecipes;
import io.github.izakyl.folkways.vanilla.cookery.KitchenWork;
import io.github.izakyl.folkways.vanilla.wares.WaresContent;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

final class SteamerWork implements KitchenWork {
    private final UUID colony;
    private final UUID batch;
    private final WorldPos at;
    private final WorldPos part;
    private final Stances stances;
    private final SteamerStation.Job job;
    private final int count;
    private final KitchenBookings bookings;
    private final long generation;
    private final Runnable changed;
    private final boolean recovering;
    private final NodeSpec spec;
    private final Grown recoveryGoal;
    private Hold hold;
    private final ProcessLoop loop;
    private final KitchenClosure closure;

    SteamerWork(UUID colony, WorldPos at, WorldPos part, Stances stances, SteamerStation.Job job, int count,
                KitchenBookings bookings, Runnable changed, SteamerBatch.Batch previous) {
        this.colony = colony; this.at = at; this.part = part; this.stances = stances; this.job = job; this.count = count;
        this.bookings = bookings; this.generation = bookings.generation(at); this.changed = changed;
        recovering = previous != null; loop = new ProcessLoop(new Steps(), recovering);
        batch = recovering ? previous.id() : UUID.randomUUID();
        List<Amount> output = List.of(new Amount(Goods.specOf(job.output()), (long) count * job.output().getCount()));
        spec = NodeSpec.of(batch, CookeryContent.ID, new WorkSite.AtBlock(at), stances, new Workload.Custom())
            .needs(recovering ? List.of() : List.of(new Need(job.input(), count, true))).gives(output).leaves(output)
            .effort(WorkEffort.NONE).vocation(WaresContent.trade()).estimate(40 + Math.max(0, job.time())).doing(CookeryContent.COOKING).done();
        recoveryGoal = recovering ? bookings.recovery(at, this) : null;
        closure = new KitchenClosure(how -> {
            if (recovering) {
                SteamerStation.ended(colony, at, this);
            }
            if (hold != null) {
                hold.release(how);
                hold = null;
            }
        }, changed);
    }
    Grown recoveryGoal() { return recoveryGoal;
    }

    @Override
    public boolean producesBeforeSettlement() {
        return true; }
    public NodeSpec spec() { return spec; }
    @Override
    public List<Amount> planningLeaves(List<Amount> promised) {
        return Leaves.unpromised(spec.leaves(), promised);
    }
    public Optional<RefusalKind> planned(ServerLevel level) {
        if (!recovering) { return Optional.empty(); }
        if (generation != bookings.generation(at) || !bookings.free(at)) { return Optional.of(CookeryRefusal.STATION_CHANGED); }
        hold = bookings.hold(at, id(), spec().estimate());
        Optional<RefusalKind> refused = hold.take();
        if (refused.isEmpty()) { SteamerStation.keep(colony, at, recoveryGoal, generation); }
        return refused;
    }
    @Override
    public Optional<RefusalKind> planned(ServerLevel level, Consumer<RefusalKind> fail) {
        Optional<RefusalKind> refused = planned(level);
        if (refused.isEmpty()) {
            if (closure.closed() || bookings.cancelled(at, id(), generation)) {
                return Optional.of(CookeryRefusal.STATION_CHANGED);
            }
            closure.onWithdrawal(bookings, at, () -> fail.accept(CookeryRefusal.STATION_CHANGED));
        }
        return refused;
    }

    public Readiness readiness(ServerLevel level) {
        if (bookings.cancelled(at, id(), generation) || bookings.first(at, id())) {
            return Readiness.READY;
        }
        var found = SteamerStation.steamer(level, part);
        if (found.isEmpty() || !SteamerStation.heat(level, part.block(level))) {
            return Readiness.notYet();
        }
        var steamer = found.get();
        int[] progress = steamer.getCookingProgress();
        int[] times = steamer.getCookingTime();
        int ticks = 0;
        for (int slot = 0; slot < progress.length; slot++) {
            if (progress[slot] > 0 && !steamer.getItems().get(slot).isEmpty()) {
                ticks = Math.max(ticks, times[slot] - progress[slot]);
            }
        }
        // Every steaming slot of the batch ahead must finish before it can be unloaded.
        return ticks > 0 ? Readiness.notYet(ticks) : Readiness.notYet();
    }
    public Optional<RefusalKind> refusal(ServerLevel level) {
        if (closure.closed()) {
            return Optional.of(CookeryRefusal.STATION_CHANGED);
        }
        if (bookings.cancelled(at, id(), generation)) { return Optional.of(CookeryRefusal.STATION_CHANGED); }
        var found = SteamerStation.steamer(level, part);
        if (found.isEmpty()) { return Optional.of(CookeryRefusal.NOT_A_STATION); }
        var steamer = found.get();
        if (!loop.isFinished() && loop.isLoaded() && SteamerBatch.read(steamer, level).filter(owned -> owned.colony().equals(colony) && owned.id().equals(batch)).isEmpty()) {
            return Optional.of(CookeryRefusal.STATION_CHANGED);
        }
        if (!loop.isLoaded() && bookings.first(at, id()) && steamer.getItems().stream().anyMatch(stack -> !stack.isEmpty())) {
            return Optional.of(CookeryRefusal.STATION_BUSY);
        }
        return Optional.empty();
    }

    @Override
    public WorkHolding acquire(HoldingContext context) {
        return new ProcessHolding(loop::next, loop::over, this::commit, loop::fail);
    }

    // Put in once the steamer has heat, wait until ripe, take out.
    private final class Steps implements ProcessLoop.Steps {
        public Optional<RefusalKind> refusal(ServerLevel level) { return SteamerWork.this.refusal(level); }
        public boolean turn(ServerLevel level) { return bookings.first(at, id()); }
        public boolean loadable(ServerLevel level) {
            return SteamerStation.heat(level, part.block(level));
        }
        public WorkAction load(ServerLevel level, Worker who) { return new Action(true); }
        public boolean outputReady(ServerLevel level) {
            var steamer = SteamerStation.steamer(level, part).orElseThrow();
            return SteamerStation.ripe(steamer);
        }
        public WorkAction take(ServerLevel level, Worker who) { return new Action(false); }
    }
    public Outcome commit(ServerLevel level, Worker who) {
        return loop.isFinished() && !bookings.cancelled(at, id(), generation) ? Outcome.done()
            : Outcome.failed(loop.failure().orElse(CookeryRefusal.STATION_CHANGED));
    }

    @Override
    public KitchenClosure closure() {
        return closure;
    }

    private final class Action implements WorkAction {
        private final boolean load;
        private final NodeSpec spec;
        Action(boolean load) {
            this.load = load;
            List<Amount> output = load ? List.of() : List.of(new Amount(Goods.specOf(job.output()), (long) count * job.output().getCount()));
            spec = NodeSpec.of(UUID.randomUUID(), CookeryContent.ID, new WorkSite.AtBlock(part), stances, Workload.Once.of(20))
                .needs(load ? List.of(new Need(job.input(), count, true)) : List.of()).gives(output).leaves(output)
                .vocation(WaresContent.trade()).gesture(WorkGesture.SWING).focus(part.cell())
                .doing(load ? CookeryContent.PREPARING : CookeryContent.TAKING).done();
        }
        public NodeSpec spec() { return spec; }
        public Optional<RefusalKind> refusal(ServerLevel level) { return SteamerWork.this.refusal(level); }
        public Outcome commit(ServerLevel level, Worker who) {
            if (refusal(level).isPresent() || !bookings.first(at, SteamerWork.this.id())) {
                return Outcome.failed(CookeryRefusal.STATION_CHANGED);
            }
            var steamer = SteamerStation.steamer(level, part).orElseThrow();
            if (!SteamerStation.accessible(level, part.block(level))) { return Outcome.failed(CookeryRefusal.STATION_BUSY); }
            if (load) {
                if (!SteamerStation.heat(level, part.block(level))) { return Outcome.failed(CookeryRefusal.NO_HEAT_SOURCE); }
                ItemStack first = who.supplied().stream().filter(stack -> Goods.matches(stack, job.input())).findFirst().orElse(ItemStack.EMPTY);
                int supplied = who.supplied().stream().filter(stack -> StackIdentity.same(stack, first)).mapToInt(ItemStack::getCount).sum();
                int capacity = steamer.getBlockState().getValue(SteamerBlock.HALF) ? 4 : 8;
                if (supplied < count || count > capacity) { return Outcome.failed(CookeryRefusal.NOTHING_TO_WORK_WITH); }
                ItemStack input = first.copyWithCount(count);
                var actual = level.getRecipeManager().getRecipeFor(ModRecipes.STEAMER_RECIPE, KitchenRecipes.input(input), level)
                .map(KitchenRecipes::entry);
                if (FolkwaysVanillaConfig.refusedRecipes().contains(job.recipe()) || actual.isEmpty() || !actual.get().id().equals(job.recipe())
                        || actual.get().value().getCookTick() != job.time()
                        || !ItemStack.matches(actual.get().value().assemble(KitchenRecipes.input(input.copyWithCount(1)), level.registryAccess()), job.output())) {
                    return Outcome.failed(CookeryRefusal.RECIPE_CHANGED);
                }
                var parts = SteamerStation.parts(level, at);
                BlockPos top = parts.get(parts.size() - 1).block(level);
                SteamerLids.Cap cap = SteamerLids.close(level, top);
                boolean success;
                try { success = steamer.placeFood(level, who.body(), input); }
                catch (RuntimeException | LinkageError broken) {
                    if (input.getCount() == count) { SteamerLids.restore(level, cap); throw broken; }
                    success = true;
                    loop.fail(CookeryRefusal.STATION_CHANGED);
                }
                if (!success || input.getCount() == count) {
                    SteamerLids.restore(level, cap);
                    return Outcome.failed(CookeryRefusal.STATION_CHANGED);
                }
                loop.loaded();
                if (!input.isEmpty()) { loop.fail(CookeryRefusal.STATION_CHANGED); }
                SteamerBatch.remember(steamer, level, at, new SteamerBatch.Batch(colony, batch, job.recipe()), job.output(), job.time(), cap);
                changed.run();
                return new Outcome.Done(List.of(), List.of(), Optional.empty(), input.isEmpty() ? List.of() : List.of(input));
            }
            if (!SteamerStation.ripe(steamer)) { return Outcome.failed(CookeryRefusal.STATION_BUSY); }
            var before = BlockEntityData.saveWithoutMetadata(level.registryAccess(), steamer);
            KitchenDelivery.Result result;
            try { result = KitchenDelivery.run(level, part.block(level), who, ItemStack.EMPTY, () -> steamer.takeFood(level, who.body())); }
            catch (ItemDrops.CaptureFailure broken) {
                if (steamer.getItems().stream().anyMatch(stack -> !stack.isEmpty())) {
                    BlockEntityData.load(level.registryAccess(), steamer, before);
                    steamer.setChanged();
                    return Outcome.failed(CookeryRefusal.STATION_CHANGED);
                }
                result = new KitchenDelivery.Result(true, broken.items());
            }
            if (!result.success()) { return Outcome.failed(CookeryRefusal.STATION_CHANGED); }
            loop.finished();
            SteamerBatch.restoreLid(steamer, level);
            SteamerBatch.clear(steamer);
            changed.run();
            return new Outcome.Done(List.of(), result.outputs(), Optional.empty());
        }
    }
}

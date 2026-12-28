package io.github.izakyl.folkways.vanilla.cookery.stove;

import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.StoveBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopecookery.init.tag.TagMod;
import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.facility.api.EnsureState;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.api.Workshop;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.shell.cookery.api.StoveIgnition;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Hold;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.work.api.ToolNeed;
import io.github.izakyl.folkways.core.work.api.ToolUse;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.cookery.CookeryContent;
import io.github.izakyl.folkways.vanilla.cookery.CookeryRecipes;
import io.github.izakyl.folkways.vanilla.cookery.CookeryRefusal;
import io.github.izakyl.folkways.vanilla.cookery.KitchenBookings;
import io.github.izakyl.folkways.vanilla.wares.WaresContent;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public final class StoveWorkshops {
    public static final ToolNeed IGNITION = new ToolNeed.Tagged(TagMod.LIT_STOVE);

    private record Key(UUID colony, WorldPos at) { }
    private record Kept(Grown goal, long generation) { }
    private static final Map<Key, Kept> ACTIVE = new ConcurrentHashMap<>();

    public static List<Grown> active(UUID colony, ServerLevel level, WorldPos at, KitchenBookings bookings) {
        if (!at.in(level)) { return List.of(); }
        Key key = new Key(colony, at);
        Kept kept = ACTIVE.get(key);
        if (kept == null) { return List.of(); }
        Node node = kept.goal().nodes().get(0);
        if (bookings.valid(at, node.id(), kept.generation()) && bookings.first(at, node.id())) {
            return List.of(kept.goal());
        }
        ACTIVE.remove(key, kept);
        return List.of();
    }

    private StoveWorkshops() {
    }

    public static boolean matches(BlockState state) { return state.is(CookeryRecipes.value(ModBlocks.STOVE)); }
    public static BlockPos anchor(Level level, BlockPos cell) { return cell; }

    public static Optional<Workshop> freeze(UUID key, UUID colony, ServerLevel level, WorldPos at,
                                            Stances stances, KitchenBookings bookings, Runnable changed) {
        return Optional.empty();
    }

    public static List<Grown> recovery(UUID colony, ServerLevel level, WorldPos at, Stances stances,
                                       KitchenBookings bookings, Runnable changed) {
        List<Grown> active = active(colony, level, at, bookings);
        if (!active.isEmpty()) { return active; }
        return bookings.free(at) && at.in(level) && level.isLoaded(at.block(level))
                && matches(level.getBlockState(at.block(level)))
                && !level.getBlockState(at.block(level)).getValue(StoveBlock.LIT) && StoveIgnition.dry(level, at)
            ? List.of(new Light(colony, at, stances, bookings, changed).goal) : List.of();
    }

    public static void release(UUID colony, ServerLevel level, WorldPos at) {
        ACTIVE.remove(new Key(colony, at));
    }

    public static void stop(UUID colony, Closing why) {
        ACTIVE.keySet().removeIf(key -> key.colony().equals(colony));
    }

    static final class Light implements Node {
        private final UUID colony;
        private final WorldPos at;
        private final KitchenBookings bookings;
        private final long generation;
        private final Runnable changed;
        private final NodeSpec spec;
        private final Grown goal;
        private final EnsureState ignition;
        private Hold hold;

        Light(UUID colony, WorldPos at, Stances stances, KitchenBookings bookings, Runnable changed) {
            this.colony = colony;
            this.at = at;
            this.bookings = bookings;
            this.generation = bookings.generation(at);
            this.changed = changed;
            UUID id = UUID.nameUUIDFromBytes(("stove/" + colony + "/" + at).getBytes(StandardCharsets.UTF_8));
            spec = NodeSpec.of(id, CookeryContent.ID, new WorkSite.AtBlock(at), stances, Workload.Once.of(20))
                .tools(new ToolUse(IGNITION, 0)).vocation(WaresContent.trade()).gesture(WorkGesture.SWING)
                .focus(at.cell()).doing(WaresContent.FUELING).done();
            ignition = new EnsureState(level -> level.getBlockState(at.block(level)).getValue(StoveBlock.LIT),
                level -> StoveIgnition.dry(level, at), this::ignite);
            goal = bookings.recovery(at, this);
        }

        public NodeSpec spec() { return spec; }
        public Optional<RefusalKind> planned(ServerLevel level) {
            if (generation != bookings.generation(at)) {
                return Optional.of(CookeryRefusal.STATION_CHANGED);
            }
            hold = bookings.hold(at, id(), spec().estimate());
            Optional<RefusalKind> refused = hold.take();
            if (refused.isEmpty()) { ACTIVE.put(new Key(colony, at), new Kept(goal, generation)); }
            return refused;
        }
        public Readiness readiness(ServerLevel level) {
            return Readiness.of(refusal(level).isPresent() || bookings.first(at, id()) && ignition.readiness(level).isReady());
        }
        public Optional<RefusalKind> refusal(ServerLevel level) {
            if (bookings.cancelled(at, id(), generation)) {
                return Optional.of(CookeryRefusal.STATION_CHANGED);
            }
            return !at.in(level) || !level.isLoaded(at.block(level)) || !matches(level.getBlockState(at.block(level)))
                ? Optional.of(CookeryRefusal.NOT_A_STATION) : Optional.empty();
        }
        public Outcome commit(ServerLevel level, Worker who) {
            if (refusal(level).isPresent() || !bookings.first(at, id()) || !at.in(level)
                    || !level.isLoaded(at.block(level)) || !matches(level.getBlockState(at.block(level)))) {
                return Outcome.failed(CookeryRefusal.STATION_CHANGED);
            }
            return ignition.commit(level, who);
        }

        private Outcome ignite(ServerLevel level, Worker who) {
            if (!StoveIgnition.dry(level, at)) {
                return Outcome.failed(CookeryRefusal.NO_HEAT_SOURCE);
            }
            boolean lit = StoveIgnition.light(level, at, who.body(), who.held(IGNITION));
            who.pack().setChanged();
            changed.run();
            return lit ? Outcome.done() : Outcome.failed(CookeryRefusal.NOTHING_TO_WORK_WITH);
        }
        public void ended(ServerLevel level, Ending how) {
            ACTIVE.computeIfPresent(new Key(colony, at), (key, kept) -> kept.goal().nodes().get(0) == this ? null : kept);
            if (hold != null) {
                hold.release(how);
                hold = null;
            }
            changed.run();
        }
    }
}

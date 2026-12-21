package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.LaborRefusal;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.WorkEffort;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

final class SleepAction implements Node {

    private static final int RESTORATIVE_SLEEP_DIVISOR = 4;

    // Only gestures currently lying down participate in a player sleep skip.
    private static final Set<SleepAction> SLEEPERS = Collections.newSetFromMap(new WeakHashMap<>());

    private final LivingPresence works;
    private final NodeSpec spec;
    private final int ticks;
    // The resident whose schedule this night belongs to, when it was asked for by one; null for any other sleep.
    private final Resident scheduled;
    // Whether this is the night's own block of sleep, which the day boundary ends. A nap taken by day as a last
    // resort keeps the length it asked for, and only a slot boundary ends it.
    private final boolean block;
    private int sleptTicks;
    private long skippedTicks;
    private int pendingAdvance;
    private UUID resident;
    private LivingEntity sleeper;
    private BlockWatch.Handle blockWatch;
    private boolean credited;

    SleepAction(LivingPresence works, ServerLevel level, BlockPos bed, int ticks) {
        this(works, level, bed, ticks, null, false);
    }

    SleepAction(LivingPresence works, ServerLevel level, BlockPos bed, int ticks, Resident scheduled, boolean block) {
        this.works = works;
        this.ticks = ticks;
        this.scheduled = scheduled;
        this.block = block;
        this.spec = NodeSpec.of(UUID.randomUUID(), LivingContent.ID, WorkSite.at(level, bed),
                Stances.of(level, Reach.workableCells(level, bed))
                    .orElseGet(() -> Stances.at(level, bed)),
                Workload.Once.of(ticks))
            .gesture(new WorkGesture() {
                @Override
                public void progress(LivingEntity body, int tick, int duration, BlockPos at) {
                    if (sleeper == null) {
                        sleeper = body;
                        if (bedExists(level)) {
                            WorkGesture.LIE.perform(body, 0, at);
                            SLEEPERS.add(SleepAction.this);
                        }
                    }
                    if (tick < duration && sleeper == body && inBed(level)) {
                        if (sleptTicks == 0) {
                            resident = body.getUUID();
                            works.trackSleep(resident, SleepAction.this);
                        }
                        sleptTicks++;
                    }
                }

                @Override
                public void release(LivingEntity body) {
                    if (sleeper != null) {
                        SLEEPERS.remove(SleepAction.this);
                        WorkGesture.LIE.release(sleeper);
                        sleeper = null;
                    }
                }
            })
            .effort(WorkEffort.NONE)
            .doing(LivingContent.SLEEPING)
            .done();
    }

    Rest preview(Rest rest, double rate) {
        return rest.preview((sleptTicks + skippedTicks) * rate);
    }

    static void skip(ServerLevel level, long skipped) {
        for (SleepAction sleep : SLEEPERS) {
            if (sleep.inBed(level)) {
                // A skip can last past the scheduled wake-up. Credit the entire interval.
                sleep.skippedTicks += skipped;
                sleep.pendingAdvance = (int) Math.min(sleep.ticks, sleep.pendingAdvance + skipped);
            }
        }
    }

    @Override
    public int takeWindupAdvance() {
        int advance = pendingAdvance;
        pendingAdvance = 0;
        return advance;
    }

    @Override
    public NodeSpec spec() {
        return spec;
    }

    @Override
    public Optional<RefusalKind> planned(ServerLevel level, Consumer<RefusalKind> fail) {
        BlockPos bed = spec.site().cell();
        blockWatch = BlockWatch.watch(level, BlockWatch.Shape.cells(java.util.List.of(bed)), Interests.BED, changes -> {
            if (!bedExists(level)) {
                fail.accept(LaborRefusal.WORK_BROKE);
            }
        });
        return Optional.empty();
    }

    @Override
    public void ended(ServerLevel level, Ending how) {
        works.forgetSleep(resident, this);
        if (blockWatch != null) {
            blockWatch.close();
            blockWatch = null;
        }
    }

    @Override
    public boolean resumesWindup() {
        return true;
    }

    @Override
    public Optional<RefusalKind> refusal(ServerLevel level) {
        if (sleeper != null && !inBed(level)) {
            return Optional.of(LaborRefusal.WORK_BROKE);
        }
        // The day boundary is a hard edge: a night the schedule has left ends at once, whatever its workload
        // still asks for, and a clock that jumped never leaves a sleeper in a working slot.
        if (block && works.sleepOverdue(level, scheduled)) {
            pendingAdvance = ticks;
        }
        return Optional.empty();
    }

    private boolean bedExists(ServerLevel level) {
        return WorldSpaces.storage(level, spec.site().where())
            .filter(level::isLoaded).filter(at -> Housing.isBed(level.getBlockState(at))).isPresent();
    }

    private boolean inBed(ServerLevel level) {
        return sleeper != null && sleeper.level() == level && sleeper.isAlive() && bedExists(level)
            && sleeper.getSleepingPos().filter(at -> Housing.isBed(level.getBlockState(at))).isPresent();
    }

    @Override
    public Outcome commit(ServerLevel level, Worker who) {
        // The workload ran out in bed: credit what the gesture counted, so a tick missed at the edges never costs
        // the whole night.
        if (sleptTicks == 0 || !inBed(level)) {
            return Outcome.failed(LaborRefusal.WORK_BROKE);
        }
        if (!credited) {
            works.forgetSleep(resident, this);
            credited = true;
            if (!works.slept(who.resident().id(), sleptTicks + skippedTicks, level, true)) {
                return Outcome.failed(LivingRefusal.NOT_ON_THE_BOOKS);
            }
        }
        return Outcome.done();
    }

    @Override
    public void released(ServerLevel level, Worker who, Ending how) {
        if (!credited && sleptTicks > 0) {
            works.forgetSleep(resident, this);
            credited = true;
            boolean restorative = (sleptTicks + skippedTicks) * RESTORATIVE_SLEEP_DIVISOR >= ticks;
            works.slept(who.resident().id(), sleptTicks + skippedTicks, level, restorative);
        }
    }
}

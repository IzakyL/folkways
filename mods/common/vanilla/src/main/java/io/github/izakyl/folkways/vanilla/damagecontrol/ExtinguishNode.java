package io.github.izakyl.folkways.vanilla.damagecontrol;

import io.github.izakyl.folkways.core.work.api.LaborRefusal;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Conveyance;
import io.github.izakyl.folkways.core.resident.api.Going;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.work.api.Recourse;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.support.WorkStances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

final class ExtinguishNode implements Node {
    private static final TicketType<UUID> RESPONSE = TicketType.create("folkways_fire_response",
        UUID::compareTo);

    private final NodeSpec spec;
    private final WorldPos target;
    private final UUID worker;
    private final Incidents incidents;
    private final BooleanSupplier enabled;
    private final SuppressionMethod.Plan plan;
    private SuppressionSession session;
    private final Consumer<ExtinguishNode> stopped;
    private final Consumer<ServerLevel> changed;
    private Conveyance walking;
    private final Set<WorldPos> destinations;
    private Worker operator;
    private Outcome result;
    private int interaction;
    private long settleUntil = Long.MIN_VALUE;
    private boolean closed;
    private ServerLevel heldLevel;
    private ChunkPos heldChunk;

    ExtinguishNode(WorldPos target, UUID worker, SuppressionMethod.Plan plan, Incidents incidents,
            BooleanSupplier enabled, Consumer<ExtinguishNode> stopped, Consumer<ServerLevel> changed) {
        this(target, worker, null, plan, incidents, enabled, stopped, changed);
    }

    ExtinguishNode(WorldPos target, UUID worker, UUID facility, SuppressionMethod.Plan plan, Incidents incidents,
        BooleanSupplier enabled, Consumer<ExtinguishNode> stopped, Consumer<ServerLevel> changed) {
        this.changed = changed;
        this.stopped = stopped;
        this.target = target;
        this.worker = worker;
        this.incidents = incidents;
        this.enabled = enabled;
        this.plan = plan;
        destinations = plan.destinations();
        var builder = NodeSpec.of(UUID.randomUUID(), DamageControlContent.ID, new WorkSite.AtBlock(target),
            plan.stances(), (Workload.Continuous) this::advance)
            .vocation(DamageControlContent.trade())
            .gesture(WorkGesture.SWING)
            .focus(target.cell())
            .doing(DamageControlContent.EXTINGUISHING);
        if (facility != null) {
            builder.facility(facility);
        }
        spec = builder.done();
    }

    @Override
    public NodeSpec spec() {
        return spec;
    }

    @Override
    public Optional<RefusalKind> planned(ServerLevel level) {
        if (!continues(level)) {
            return Optional.of(DamageControlRefusal.NOT_LOADED);
        }
        if (heldLevel == null) {
            // Long-range suppression can outlive the ticket that loaded the observed fire. Retain only
            // this accepted response's target, without loading chunks during speculative discovery.
            heldLevel = level;
            heldChunk = new ChunkPos(target.block(level));
            level.getChunkSource().addRegionTicket(RESPONSE, heldChunk, 0, id());
        }
        return Optional.empty();
    }

    WorldPos target() {
        return target;
    }

    boolean continues(ServerLevel level) {
        return !closed && enabled.getAsBoolean() && target.in(level) && level.isLoaded(target.block(level))
            && FireSurvey.fire(level.getBlockState(target.block(level)));
    }

    @Override
    public Optional<UUID> worker() {
        return Optional.of(worker);
    }

    @Override
    public Readiness readiness(ServerLevel level) {
        if (result instanceof Outcome.Done) {
            return Readiness.READY;
        }
        return Readiness.of(!closed && enabled.getAsBoolean() && target.in(level) && level.isLoaded(target.block(level))
            && incidents.claim(target, worker, id(),
                FolkwaysVanillaConfig.damageControlConcurrency()));
    }

    private boolean advance(ServerLevel level, Worker who) {
        operator = who;
        if (closed || !enabled.getAsBoolean() || !target.in(level) || !level.isLoaded(target.block(level))) {
            result = Outcome.failed(DamageControlRefusal.NOT_LOADED);
            close();
            return false;
        }
        if (!FireSurvey.fire(level.getBlockState(target.block(level)))) {
            result = Outcome.done();
            close();
            changed.accept(level);
            return false;
        }
        if (Facilities.protectedAt(level, target.block(level))) {
            result = Outcome.failed(LaborRefusal.PROTECTED_FACILITY);
            close();
            return false;
        }
        if (settleUntil != Long.MIN_VALUE) {
            if (level.getGameTime() < settleUntil) {
                return true;
            }
            VanillaSmother.remove(level, target.block(level));
            result = Outcome.done();
            changed.accept(level);
            return false;
        }
        if (session == null) {
            if (interaction++ < 10) {
                return true;
            }
            session = plan.opening().get().orElse(null);
            if (session == null) {
                result = Outcome.failed(plan.refusal().get());
                return false;
            }
        }
        if (!session.valid()) {
            result = Outcome.failed(DamageControlRefusal.NOT_LOADED);
            close();
            return false;
        }
        if (!destinations.isEmpty() && !WorkStances.standingIn(who.body(), new Stances.Cells(destinations))) {
            if (walking == null) {
                var body = Bodies.of(who.body()).orElseThrow();
                walking = body.locomotion().along(1, DamageControlRefusal.NO_REACH);
                walking.setOut(level, who.body(), destinations);
            }
            if (walking.step(level, who.body(), destinations) instanceof Going.Failed failure) {
                result = Outcome.failed(failure.why());
                close();
                return false;
            }
            return true;
        }
        Outcome attempted = session.suppress(level, target.block(level));
        boolean performed = session.performed();
        close();
        if (performed && FireSurvey.fire(level.getBlockState(target.block(level)))) {
            settleUntil = level.getGameTime() + 5;
            changed.accept(level);
            return true;
        }
        result = attempted;
        changed.accept(level);
        return false;
    }

    @Override
    public Outcome commit(ServerLevel level, Worker who) {
        if (result != null) {
            return result;
        }
        if (!readiness(level).isReady()) {
            return Outcome.failed(DamageControlRefusal.NOT_LOADED);
        }
        BlockPos at = target.block(level);
        if (!FireSurvey.fire(level.getBlockState(at))) {
            return Outcome.done();
        }
        interaction = 10;
        return advance(level, who) ? Outcome.failed(DamageControlRefusal.BUSY) : result;
    }

    @Override
    public Recourse failing(ServerLevel level, RefusalKind why) {
        result = Outcome.failed(why);
        return Recourse.FAIL;
    }

    Optional<RefusalKind> failure() {
        return result instanceof Outcome.Failed failed ? Optional.of(failed.why()) : Optional.empty();
    }

    void cancel() {
        closed = true;
        close();
        incidents.release(target, worker, id());
        stopped.accept(this);
    }

    void resolved(ServerLevel level) {
        result = Outcome.done();
        closed = true;
        close();
        incidents.release(target, worker, id());
        stopped.accept(this);
    }

    @Override
    public void released(ServerLevel level, Worker who, Ending how) {
        closed = true;
        close();
        incidents.release(target, worker, id());
        stopped.accept(this);
    }

    @Override
    public void ended(ServerLevel level, Ending how) {
        closed = true;
        close();
        incidents.release(target, worker, id());
        stopped.accept(this);
    }

    private void close() {
        if (heldLevel != null) {
            heldLevel.getChunkSource().removeRegionTicket(RESPONSE, heldChunk, 0, id());
            heldLevel = null;
            heldChunk = null;
        }
        if (walking != null && operator != null && operator.body().level() instanceof ServerLevel level) {
            walking.release(level, operator.body());
            walking = null;
        }
        if (session != null) {
            session.close();
            session = null;
        }
    }
}

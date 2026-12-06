package io.github.izakyl.folkways.vanilla.patrol;

import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;

/**
 * A sentry keeping its footing in a drawn zone: ordinary duty work, not a post. It stands there and watches for as long
 * as its assignment holds; a weapon station in a zone is a seat post instead.
 */
final class SentryStand implements Node, Workload.Continuous {
    private final SentryWatch watch;
    private final UUID resident;
    private final NodeSpec spec;
    private Worker operator;
    private boolean stopped;

    SentryStand(SentryWatch watch, UUID resident, WorldPos at, Stances standing) {
        this.watch = watch;
        this.resident = resident;
        var builder = NodeSpec.of(UUID.randomUUID(), SentryPosts.ID, new WorkSite.AtBlock(at), standing, this)
            .vocation(PatrolContent.trade());
        watch.describe(builder);
        spec = builder.done();
        watch.stand(this);
    }

    @Override
    public NodeSpec spec() {
        return spec;
    }

    @Override
    public Optional<UUID> worker() {
        return Optional.of(resident);
    }

    @Override
    public Readiness readiness(ServerLevel level) {
        return Readiness.of(!stopped && watch.ready(level));
    }

    @Override
    public boolean admits(ServerLevel level, Mob body) {
        return watch.admits(body);
    }

    @Override
    public boolean directTravel() {
        return watch.directTravel();
    }

    @Override
    public boolean staysAtWorkSite() {
        return true;
    }

    @Override
    public boolean holds(ServerLevel level, Worker who) {
        if (stopped || !watch.ready(level) || !watch.admits(who.body())) {
            return false;
        }
        operator = who;
        watch.onDuty(level, who, List.of());
        return true;
    }

    @Override
    public Outcome commit(ServerLevel level, Worker who) {
        return Outcome.done();
    }

    @Override
    public void released(ServerLevel level, Worker who, Ending how) {
        release();
    }

    @Override
    public void ended(ServerLevel level, Ending how) {
        stopped = true;
        release();
    }

    /** The watch no longer holds: its weapon and fire unit are let go, and the stand watches again if it still may. */
    void stop() {
        release();
    }

    private void release() {
        if (operator != null) {
            watch.leave(operator.body());
            operator = null;
        }
    }
}

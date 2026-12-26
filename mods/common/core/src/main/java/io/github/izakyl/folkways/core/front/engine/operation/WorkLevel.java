package io.github.izakyl.folkways.core.front.engine.operation;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.facility.api.Trial;
import io.github.izakyl.folkways.core.front.engine.colony.Residents;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Licences;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

/** The work rules of one level: a loaded resident, a group or the colony, which are kept apart but edited alike. */
public interface WorkLevel {

    /** Whether the vocation is there to be set; a resident's kind may never take it up. */
    boolean takes(Vocation vocation);

    WorkRule own(Vocation vocation);

    void set(Vocation vocation, WorkRule rule);

    boolean allowed(Vocation vocation);

    Keenness priority(Vocation vocation);

    static Optional<WorkLevel> of(Colony colony, MinecraftServer server, UUID scope) {
        if (ResidentGroups.assignable(colony, scope)) {
            return Residents.of(colony, server, scope).map(body -> of(colony, body));
        }
        return Operators.settable(colony, scope, false) ? Optional.of(new Shared(colony, scope)) : Optional.empty();
    }

    static WorkLevel of(Body body) {
        return new Personal(body);
    }

    /** A resident's level in a colony, or in a trial of it, which holds the rules set there until it is committed. */
    static WorkLevel of(Colony colony, Body body) {
        return colony instanceof Trial trial ? new Tried(trial, body) : of(body);
    }

    /** A resident as a trial would have it. */
    record Tried(Trial trial, Body body) implements WorkLevel {
        @Override
        public boolean takes(Vocation vocation) {
            return body.licences().trade(vocation).isPresent();
        }

        @Override
        public WorkRule own(Vocation vocation) {
            return trial.personal(body.id(), vocation.id()).orElseGet(() -> of(body).own(vocation));
        }

        @Override
        public void set(Vocation vocation, WorkRule rule) {
            trial.personal(body.id(), vocation.id(), rule);
        }

        private WorkRule rule(Vocation vocation) {
            return own(vocation).over(ResidentSettings.read(trial).work(body.id(), vocation.id()));
        }

        @Override
        public boolean allowed(Vocation vocation) {
            return Participations.between(body.kind().id(), Stake.vocation(vocation.id())) == Participation.ALWAYS
                || rule(vocation).allowed().orElse(vocation.defaultAllowed());
        }

        @Override
        public Keenness priority(Vocation vocation) {
            return rule(vocation).priority().orElse(vocation.defaultPriority());
        }
    }

    record Personal(Body body) implements WorkLevel {
        private Licences.Trade trade(Vocation vocation) {
            return body.licences().trade(vocation).orElseThrow();
        }

        @Override
        public boolean takes(Vocation vocation) {
            return body.licences().trade(vocation).isPresent();
        }

        @Override
        public WorkRule own(Vocation vocation) {
            return body.licences().own(trade(vocation));
        }

        @Override
        public void set(Vocation vocation, WorkRule rule) {
            ResidentChanges.work(body, vocation, (licences, trade) -> licences.setOwn(trade, rule));
        }

        @Override
        public boolean allowed(Vocation vocation) {
            return body.licences().allows(trade(vocation));
        }

        @Override
        public Keenness priority(Vocation vocation) {
            return body.licences().keennessOf(trade(vocation));
        }
    }

    record Shared(Colony colony, UUID scope) implements WorkLevel {
        @Override
        public boolean takes(Vocation vocation) {
            return true;
        }

        @Override
        public WorkRule own(Vocation vocation) {
            return ResidentSettings.read(colony).own(scope).work().getOrDefault(vocation.id(), WorkRule.FOLLOW);
        }

        @Override
        public void set(Vocation vocation, WorkRule rule) {
            ResidentSettings.edit(colony, scope, level -> level.work(vocation.id(), rule));
        }

        @Override
        public boolean allowed(Vocation vocation) {
            return ResidentSettings.read(colony).work(scope, vocation.id()).allowed().orElse(vocation.defaultAllowed());
        }

        @Override
        public Keenness priority(Vocation vocation) {
            return ResidentSettings.read(colony).work(scope, vocation.id()).priority().orElse(vocation.defaultPriority());
        }
    }
}

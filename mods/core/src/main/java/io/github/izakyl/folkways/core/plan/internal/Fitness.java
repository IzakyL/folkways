package io.github.izakyl.folkways.core.plan.internal;

import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.support.Tools;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

// Whether one resident can do a piece of work alone: the trade and the tools every step of it asks for, whoever it
// is bound to, and a pack big enough for the most it holds at once. The plan grows work only for someone fit for it,
// and the schedule gives work only to whoever is; both ask here, so they never disagree. A pack too full for it now
// only means waiting until it empties, which is the schedule's to arrange.
final class Fitness {

    enum Unfit {
        OFF_DUTY,
        BOUND_ELSEWHERE,
        NO_WAY,
        NO_LICENCE,
        NOT_ASSIGNED,
        NO_TOOL,
        NO_ROOM,
        // The resident's schedule has no work in this slot. It is a time, not a state: the work stays, and
        // whoever may take it when the slot turns to work.
        OFF_SCHEDULE
    }

    // `bound` is everyone some step is bound to: more than one, and no one is fit. `cells` is the room the work
    // needs in the pack at once, none when that is not asked. `putsAway` says every step only gives back what its
    // own worker carries. `local` tells whose part of the way graph reaches the work.
    record Work(List<NodeSpec> steps, Set<UUID> bound, long cells, boolean putsAway, Predicate<Crew.Hand> local) {

        Work(List<NodeSpec> steps, Set<UUID> bound, long cells) {
            this(steps, bound, cells, false, hand -> true);
        }

        Work {
            steps = List.copyOf(steps);
            bound = Set.copyOf(bound);
        }
    }

    private Fitness() {
    }

    static Optional<Unfit> of(Crew.Hand hand, Work work) {
        if (!hand.workTime()) {
            return Optional.of(Unfit.OFF_SCHEDULE);
        }
        if (!work.bound().isEmpty() && !work.bound().equals(Set.of(hand.id()))) {
            return Optional.of(Unfit.BOUND_ELSEWHERE);
        }
        if (!work.local().test(hand)) {
            return Optional.of(Unfit.NO_WAY);
        }
        if (!hand.onDuty()) {
            // Clearing its own pack takes no trade: whoever took the goods up can lay them down again.
            return hand.duty() == Crew.Duty.RETURNING && work.putsAway() ? Optional.empty() : Optional.of(Unfit.OFF_DUTY);
        }
        for (NodeSpec step : work.steps()) {
            if (step.facility().filter(facility -> !hand.operators().allows(facility)).isPresent()) {
                return Optional.of(Unfit.NOT_ASSIGNED);
            }
            if (!hand.takes(step.vocation())) {
                return Optional.of(Unfit.NO_LICENCE);
            }
        }
        for (NodeSpec step : work.steps()) {
            if (!Tools.canPrepare(hand.who().kind(), step, hand.tools(), hand.toolRules())) {
                return Optional.of(Unfit.NO_TOOL);
            }
        }
        // Whole stacks give a lower bound for native packs too. Personal supplies can reduce the
        // usable capacity below the combined load of several pickups in the same work group.
        if (work.cells() > hand.packCapacity()) {
            return Optional.of(Unfit.NO_ROOM);
        }
        return Optional.empty();
    }

    static boolean anyone(Crew crew, Work work) {
        for (Crew.Hand hand : crew.hands()) {
            if (of(hand, work).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    // Whether someone fit for the work has the room for it in their pack already, not only once it empties.
    static boolean anyoneNow(Crew crew, Work work) {
        for (Crew.Hand hand : crew.hands()) {
            if (of(hand, work).isEmpty() && (hand.space() != null || work.cells() <= hand.packCells())) {
                return true;
            }
        }
        return false;
    }
}

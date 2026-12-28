package io.github.izakyl.folkways.core.plan.internal;

import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.world.api.Stances;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class TourFitness {

    final Map<UUID, UUID> heldBy = new HashMap<>();
    private final Map<UUID, byte[]> fits = new HashMap<>();
    private WeaveView weave;
    private Islands islands;

    void know(WeaveView weave, Crew crew, Islands islands) {
        this.islands = islands;
        this.weave = weave;
        fits.clear();
        heldBy.clear();
        for (Crew.Hand hand : crew.hands()) {
            hand.holding().ifPresent(node -> heldBy.put(node, hand.id()));
        }
    }

    UUID boundWorker(UUID id, Map<UUID, UUID> seatOf) {
        for (UUID member : weave.group(id)) {
            UUID hard = requiredWorker(member);
            if (hard != null) {
                return hard;
            }
        }
        for (UUID member : weave.group(id)) {
            UUID seat = seatOf.get(member);
            if (seat != null) {
                return seat;
            }
        }
        return null;
    }

    UUID requiredWorker(UUID id) {
        UUID holder = heldBy.get(id);
        if (holder != null) {
            return holder;
        }
        UUID pinned = weave.pin(id);
        if (pinned != null) {
            return pinned;
        }
        return weave.vertex(id).node().worker().orElse(null);
    }

    private static final Unassigned.Reason[] REASONS = Unassigned.Reason.values();

    // Asked of every hand for every piece of work, more than once a schedule, and the same each time within one.
    Unassigned.Reason refusal(Crew.Hand hand, int slot, int seats, UUID id) {
        byte[] known = fits.computeIfAbsent(id, key -> new byte[seats]);
        if (slot >= known.length) {
            return unfit(hand, id);
        }
        if (known[slot] == 0) {
            Unassigned.Reason why = unfit(hand, id);
            known[slot] = (byte) (why == null ? 1 : why.ordinal() + 2);
        }
        return known[slot] == 1 ? null : REASONS[known[slot] - 2];
    }

    private Unassigned.Reason unfit(Crew.Hand hand, UUID id) {
        Set<UUID> bound = new LinkedHashSet<>();
        List<NodeSpec> steps = new ArrayList<>();
        boolean putsAway = true;
        for (UUID member : weave.group(id)) {
            if (hand.personalOnly() && weave.vertex(member).node().worker().filter(hand.id()::equals).isEmpty()) {
                return Unassigned.Reason.NO_FREE_HAND;
            }
            Vertex vertex = weave.vertex(member);
            // As in the weave, only footings can be cut off.
            boolean footed = !vertex.plan().stands().isEmpty() || vertex.spec().stances() instanceof Stances.Cells;
            if (footed && !islands.mayReach(hand.at(), vertex.plan().stands(), vertex.spec().site().where())) {
                return Unassigned.Reason.NO_WAY;
            }
            UUID pinned = requiredWorker(member);
            if (pinned != null) {
                bound.add(pinned);
            }
            steps.add(weave.vertex(member).spec());
            putsAway &= weave.vertex(member).node().putsAway();
        }
        return Fitness.of(hand, new Fitness.Work(steps, bound, 0, putsAway, any -> true)).map(unfit -> switch (unfit) {
            case OFF_DUTY -> Unassigned.Reason.NO_FREE_HAND;
            case BOUND_ELSEWHERE -> Unassigned.Reason.SAME_WORKER_SPLIT;
            case NO_WAY -> Unassigned.Reason.NO_WAY;
            case NO_LICENCE -> Unassigned.Reason.NO_LICENCE;
            case NOT_ASSIGNED -> Unassigned.Reason.NOT_ASSIGNED;
            case NO_TOOL -> Unassigned.Reason.NO_TOOL;
            case NO_ROOM -> Unassigned.Reason.PACK_FULL;
        }).orElse(null);
    }

    void clear() {
        fits.clear();
    }
}

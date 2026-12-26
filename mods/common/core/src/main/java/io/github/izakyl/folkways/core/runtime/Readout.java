package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.plan.internal.Crew;
import io.github.izakyl.folkways.core.plan.internal.Diagnosis;
import io.github.izakyl.folkways.core.plan.internal.Schedule;
import io.github.izakyl.folkways.core.plan.internal.Shortfall;
import io.github.izakyl.folkways.core.plan.internal.Unassigned;
import io.github.izakyl.folkways.core.plan.internal.Vertex;
import io.github.izakyl.folkways.core.plan.internal.WeaveView;
import io.github.izakyl.folkways.core.plan.internal.Why;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeState;
import io.github.izakyl.folkways.core.work.internal.BodyRunner;
import io.github.izakyl.folkways.core.work.internal.Phases;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class Readout {

    private static final int LONG_ENOUGH = 200;

    private static final int MOST_MISSING = 6;

    private int bodies;
    private int messages;
    private int didFinish;
    private final Map<String, Integer> completed = new LinkedHashMap<>();
    private int didRelease;
    private final Map<String, Integer> didRefuse = new LinkedHashMap<>();
    private final Map<String, Integer> didBreak = new LinkedHashMap<>();

    void froze(int bodies, int messages) {
        this.bodies = bodies;
        this.messages = messages;
    }

    void finished(Node node) {
        didFinish++;
        completed(node);
    }

    void completed(Node node) {
        if (node != null) completed.merge(node.spec().owner() + "/" + node.getClass().getSimpleName(), 1, Integer::sum);
    }

    void released() {
        didRelease++;
    }

    void refused(RefusalKind why) {
        didRefuse.merge(named(why), 1, Integer::sum);
    }

    void broke(String item) {
        didBreak.merge(item, 1, Integer::sum);
    }

    String line(Map<UUID, Vertex> graph, Phases phases, Schedule schedule, Diagnosis diagnosis,
            Runners runners, long solvingNanos) {
        StringBuilder said = new StringBuilder("bodies=").append(bodies)
            .append(" messages=").append(messages)
            .append(" nodes=").append(graph.size())
            .append(" tours=").append(schedule.tours().size())
            .append(" phases=").append(histogram(phases))
            .append(" done=").append(didFinish)
            .append(" released=").append(didRelease);
        if (!diagnosis.unassigned().isEmpty()) {
            Map<Unassigned.Reason, Integer> why = new EnumMap<>(Unassigned.Reason.class);
            for (Unassigned nobody : diagnosis.unassigned()) {
                why.merge(nobody.why(), 1, Integer::sum);
            }
            said.append(" unassigned=").append(why);
        }
        Map<UUID, Unassigned.Reason> waiting = new LinkedHashMap<>();
        for (Unassigned nobody : diagnosis.unassigned()) {
            waiting.put(nobody.node(), nobody.why());
        }
        said.append(" unassignedNodes=").append(waiting);
        Map<String, Integer> waitingKinds = new LinkedHashMap<>();
        for (Unassigned nobody : diagnosis.unassigned()) {
            Vertex vertex = graph.get(nobody.node());
            if (vertex != null) {
                Node node = vertex.node();
                String key = nobody.why() + "/" + node.spec().owner() + "/" + node.getClass().getSimpleName();
                waitingKinds.merge(key, 1, Integer::sum);
            }
        }
        said.append(" unassignedKinds=").append(waitingKinds);
        if (!diagnosis.shortfalls().isEmpty()) {
            said.append(" shortfall=").append(diagnosis.shortfalls().size())
                .append(whyOf(diagnosis.shortfalls()))
                .append(" missing=").append(missingOf(diagnosis.shortfalls()));
        }
        if (!diagnosis.refused().isEmpty()) {
            said.append(" turned=").append(diagnosis.refused().size());
        }
        if (!didRefuse.isEmpty()) {
            said.append(" refused=").append(didRefuse);
        }
        if (!didBreak.isEmpty()) {
            said.append(" broke=").append(didBreak);
        }
        Map<String, Integer> standing = new LinkedHashMap<>();
        int skipped = 0;
        for (BodyRunner runner : runners.all()) {
            skipped += runner.skippedCount();
            standing.merge(runner.standing(), 1, Integer::sum);
        }
        if (!standing.isEmpty()) {
            said.append(" standing=").append(standing);
        }
        if (skipped > 0) {
            said.append(" skipped=").append(skipped);
        }
        if (!completed.isEmpty()) said.append(" completed=").append(completed);
        if (solvingNanos > 0) {
            said.append(" solving");
            if (solvingNanos >= 1_000_000_000L) {
                said.append('=').append(solvingNanos / 1_000_000_000L).append('s');
            }
        }
        return said.toString();
    }

    String consumeLine(Map<UUID, Vertex> graph, Phases phases, Schedule schedule, Diagnosis diagnosis,
            Runners runners, long solvingNanos) {
        String line = line(graph, phases, schedule, diagnosis, runners, solvingNanos);
        completed.clear();
        didFinish = 0;
        didRelease = 0;
        didRefuse.clear();
        didBreak.clear();
        runners.all().forEach(BodyRunner::consumeSkipped);
        return line;
    }

    List<String> stalls(Map<UUID, Vertex> graph, Phases phases, Runners runners,
            java.util.function.Function<UUID, String> why, java.util.function.Function<UUID, String> key) {
        List<String> lines = new ArrayList<>();
        Map<String, Integer> heads = new java.util.TreeMap<>();
        Map<String, Integer> routes = new java.util.TreeMap<>();
        for (BodyRunner runner : runners.all()) {
            if (runner.stalledTicks() > 0) {
                List<UUID> queued = runner.queued();
                UUID head = queued.isEmpty() ? null : queued.get(0);
                lines.add("stall body=" + brief(runner.resident())
                    + " for=" + runner.stalledTicks() + "t"
                    + " head=" + brief(head) + " " + where(graph, phases, head)
                    + " queued=" + queued.size()
                    + (head == null ? "" : " " + why.apply(head)));
                if (head != null) {
                    heads.merge(key.apply(head), 1, Integer::sum);
                }
                for (UUID each : queued) {
                    routes.merge(key.apply(each), 1, Integer::sum);
                }
            }
            if (runner.busyTicks() >= LONG_ENOUGH) {
                lines.add("busy body=" + brief(runner.resident())
                    + " for=" + runner.busyTicks() + "t " + runner.standing()
                    + runner.inHand()
                        .map(node -> " node=" + brief(node.id())
                            + " at " + node.spec().site().where())
                        .orElse(" (its own business, not a node)"));
            }
        }
        if (!heads.isEmpty()) {
            lines.add("stallHeads=" + heads);
            lines.add("stallRoutes=" + routes);
        }
        return lines;
    }

    List<String> unassigned(WeaveView graph, Diagnosis diagnosis, List<Crew.Hand> hands) {
        if (diagnosis.unassigned().isEmpty()) return List.of();
        List<String> lines = new ArrayList<>();
        Map<UUID, Unassigned> waiting = new LinkedHashMap<>();
        diagnosis.unassigned().forEach(each -> waiting.put(each.node(), each));
        Map<UUID, Integer> roots = new LinkedHashMap<>();
        for (Unassigned each : diagnosis.unassigned()) {
            UUID root = each.node();
            java.util.Set<UUID> seen = new java.util.LinkedHashSet<>();
            while (seen.add(root)) {
                Unassigned held = waiting.get(root);
                if (held == null || held.blockedBy() == null) break;
                root = held.blockedBy();
            }
            roots.merge(root, 1, Integer::sum);
            lines.add("unassigned node=" + each.node() + " why=" + each.why()
                + " blockedBy=" + each.blockedBy() + " root=" + root);
        }
        roots.forEach((id, count) -> {
            Vertex vertex = graph.vertex(id);
            if (vertex == null) {
                lines.add("unassignedRoot node=" + id + " dependents=" + count + " offGraph=true");
                return;
            }
            Node node = vertex.node();
            lines.add("unassignedRoot node=" + id + " dependents=" + count
                + " kind=" + node.getClass().getSimpleName() + " site=" + node.spec().site()
                + " stances=" + node.spec().stances().cells() + " placement=" + vertex.plan()
                + " before=" + graph.before(id) + " group=" + graph.group(id) + " pin=" + graph.pin(id)
                + " needs=" + node.spec().needs() + " gives=" + node.spec().gives());
        });
        for (Crew.Hand hand : hands) {
            lines.add("unassignedHand resident=" + hand.id() + " at=" + hand.at()
                + " pack=" + hand.packCells() + "/" + hand.packCapacity()
                + " holding=" + hand.holding() + " cargo=" + hand.cargo() + " tools=" + hand.tools());
        }
        return lines;
    }

    private static String where(Map<UUID, Vertex> graph, Phases phases, UUID node) {
        if (node == null) {
            return "nothing queued";
        }
        Vertex vertex = graph.get(node);
        if (vertex == null) {
            return "off the graph";
        }
        return phases.of(node) + " at " + vertex.node().spec().site().where();
    }

    private static Map<NodeState, Integer> histogram(Phases phases) {
        Map<NodeState, Integer> counted = new EnumMap<>(NodeState.class);
        for (NodeState phase : NodeState.values()) {
            int many = phases.in(phase).size();
            if (many > 0) {
                counted.put(phase, many);
            }
        }
        return counted;
    }

    private static String missingOf(List<Shortfall> shortfalls) {
        Map<String, Long> tally = new LinkedHashMap<>();
        for (Shortfall each : shortfalls) {
            tally.merge(String.valueOf(each.what()), each.missing(), Long::sum);
        }
        return tally.entrySet().stream()
            .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
            .limit(MOST_MISSING)
            .map(one -> one.getKey() + "=" + one.getValue())
            .collect(java.util.stream.Collectors.joining(", ", "{", tally.size() > MOST_MISSING
                ? ", +" + (tally.size() - MOST_MISSING) + " more}" : "}"));
    }

    private static String whyOf(List<Shortfall> shortfalls) {
        Map<String, Integer> tally = new LinkedHashMap<>();
        for (Shortfall each : shortfalls) {
            tally.merge(name(each.why()), 1, Integer::sum);
        }
        return tally.toString();
    }

    static String name(Why why) {
        if (why instanceof Why.Turned turned) {
            return "TURNED:" + named(turned.why());
        }
        if (why instanceof Why.Cooling) {
            return "COOLING";
        }
        if (why instanceof Why.NoSource) {
            return "NO_SOURCE";
        }
        if (why instanceof Why.NoRoom) {
            return "NO_ROOM";
        }
        if (why instanceof Why.NoWay) {
            return "NO_WAY";
        }
        if (why instanceof Why.NoHand) {
            return "NO_HAND";
        }
        throw new IllegalArgumentException("Unknown reason: " + why);
    }

    private static String named(RefusalKind why) {
        return why instanceof Enum<?> constant ? constant.name() : why.translationKey();
    }

    private static String brief(UUID id) {
        return id == null ? "-" : id.toString().substring(0, 8);
    }
}

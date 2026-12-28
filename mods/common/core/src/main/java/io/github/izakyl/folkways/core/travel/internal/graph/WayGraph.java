package io.github.izakyl.folkways.core.travel.internal.graph;

import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.transport.api.TransportTravel;
import io.github.izakyl.folkways.core.travel.api.Hop;
import io.github.izakyl.folkways.core.travel.api.Island;
import io.github.izakyl.folkways.core.travel.internal.Faring;
import io.github.izakyl.folkways.core.travel.internal.Journey;
import io.github.izakyl.folkways.core.travel.internal.Leg;
import io.github.izakyl.folkways.core.travel.internal.PathfindingLoad;
import io.github.izakyl.folkways.core.travel.internal.Urgency;
import io.github.izakyl.folkways.core.travel.internal.Ways;
import io.github.izakyl.folkways.core.world.api.Closures;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

public final class WayGraph implements Ways {

    public static final WayGraph UNBUILT =
        new WayGraph(Map.of(), Map.of(), List.of(), Map.of(), new Asked(), new Trodden(), List.of(), 0L);

    // How far apart, in blocks, an asker and its goals may stand for the walk between them to be asked outright.
    private static final int NEAR = 128;

    private final Map<ResourceLocation, Sort> sorts;
    private final Map<Tract, Waypoints.Net> nets;
    private final List<Crossing> crossings;
    private final Map<Sort, List<WorldPos>> feet;
    private final Asked asked;
    private final Trodden trodden;

    private final List<Closures.Closed> closed;

    private final long at;
    private final Islands islands;

    private final Map<Sort, Web> webs = new ConcurrentHashMap<>();

    WayGraph(Map<ResourceLocation, Sort> sorts, Map<Tract, Waypoints.Net> nets,
             List<Crossing> crossings, Map<Sort, List<WorldPos>> feet, Asked asked,
             Trodden trodden, List<Closures.Closed> closed, long at) {
        this(sorts, nets, crossings, feet, asked, trodden, closed, at, null);
    }

    WayGraph(Map<ResourceLocation, Sort> sorts, Map<Tract, Waypoints.Net> nets,
             List<Crossing> crossings, Map<Sort, List<WorldPos>> feet, Asked asked,
             Trodden trodden, List<Closures.Closed> closed, long at, WayGraph previous) {
        this.sorts = Map.copyOf(sorts);
        this.nets = Map.copyOf(nets);
        this.crossings = List.copyOf(crossings);
        this.feet = Map.copyOf(feet);
        this.asked = asked;
        this.trodden = trodden;
        this.closed = List.copyOf(closed);
        this.at = at;
        this.islands = previous != null && unchanged(previous) && at < previous.islands.expires()
            ? previous.islands : new Islands(this.nets, this.crossings,
                previous == null ? null : previous.islands, at);
    }

    // A new publication can change feet and fares without changing connectivity.
    private boolean unchanged(WayGraph previous) {
        if (nets.size() != previous.nets.size() || crossings.size() != previous.crossings.size()) {
            return false;
        }
        for (var entry : nets.entrySet()) {
            if (entry.getValue() != previous.nets.get(entry.getKey())) {
                return false;
            }
        }
        for (int i = 0; i < crossings.size(); i++) {
            Hop one = crossings.get(i).hop();
            Hop other = previous.crossings.get(i).hop();
            if (!one.boarding().equals(other.boarding()) || !one.landing().equals(other.landing())) {
                return false;
            }
        }
        return true;
    }

    @Override
    public Island island(WorldPos where) {
        return islands.at(where);
    }

    @Override
    public long islandRevision() {
        return islands.revision();
    }

    Map<Tract, Waypoints.Net> debugNets() {
        return nets;
    }

    Map<Sort, List<WorldPos>> debugFeet() {
        return feet;
    }

    List<Crossing> debugCrossings() {
        return crossings;
    }

    Set<ResourceLocation> kinds() {
        return sorts.keySet();
    }

    // `reckoning` askers only weigh a journey: they are answered from what is known of the ways to each goal.
    private record Asker(ResourceLocation kind, Urgency urgency, boolean noting, boolean reckoning) {

        Asker(ResourceLocation kind, Urgency urgency, boolean noting) {
            this(kind, urgency, noting, false);
        }
    }

    @Override
    public TransportTravel estimates() {
        return this::estimate;
    }

    private TransportTravel.Result estimate(ResourceLocation kind, WorldPos from, WorldPos to, long departure) {
        Sort sort = sorts.get(kind);
        if (sort == null) {
            return TransportTravel.LATER;
        }
        Web web = webs.computeIfAbsent(sort, this::weave);
        if (impassableAt(to)) {
            return TransportTravel.NO;
        }
        if (from.equals(to)) {
            return new TransportTravel.Yes(0, 0);
        }
        boolean leaving = closedAt(from);
        boolean entering = closedAt(to);
        if (!leaving && !entering && web.shutBetween(from, to)) {
            if (!web.hemmedBetween(from, to)) {
                return TransportTravel.NO;
            }
            leaving = web.hemmedOutOf(from, to);
            entering = web.hemmedOutOf(to, from);
        }
        long least = Long.MAX_VALUE;
        long riding = 0;
        // Native navigation is already the travel system's estimate inside closed work areas.
        if (from.sameRealm(to) && (leaving || entering)) {
            least = walk(from, Set.of(to));
        }
        IntArrayList starts = leaving ? web.in(from.realm()) : new IntArrayList();
        IntArrayList ends = entering ? web.in(to.realm()) : new IntArrayList();
        if (!leaving && web.at(from) >= 0) {
            starts.add(web.at(from));
        }
        if (!entering && web.at(to) >= 0) {
            ends.add(web.at(to));
        }
        int[] lastWalk = new int[ends.size()];
        for (int at = 0; at < ends.size(); at++) {
            int end = ends.getInt(at);
            lastWalk[at] = entering ? walk(web.cellAt(end), Set.of(to)) : web.approach(to, end);
        }
        for (int start : starts) {
            int approach = leaving ? walk(from, Set.of(web.cellAt(start))) : web.approach(from, start);
            Arrival[] arrivals = new Arrival[ends.size()];
            route(web, kind, start, ends, Math.addExact(departure, approach), false, arrivals);
            for (int at = 0; at < ends.size(); at++) {
                int end = ends.getInt(at);
                if (!web.joined(start, end)) {
                    continue;
                }
                int last = lastWalk[at];
                if (start == end) {
                    long ticks = leaving || entering ? (long) approach + last : walk(from, Set.of(to));
                    if (ticks < least) {
                        least = ticks;
                        riding = 0;
                    }
                    continue;
                }
                Arrival arrival = arrivals[at];
                if (arrival != null) {
                    long ticks = approach + arrival.walked() + arrival.ridden() + last;
                    if (ticks < least) {
                        least = ticks;
                        riding = arrival.ridden();
                    }
                }
            }
        }
        return least == Long.MAX_VALUE ? TransportTravel.LATER : new TransportTravel.Yes(least - riding, riding);
    }

    @Override
    public Faring reckon(Resident who, WorldPos from, Set<WorldPos> goals) {
        Sort sort = sorts.get(who.routeKind());
        return sort == null ? Faring.LATER
            : fare(new Asker(who.routeKind(), Urgency.PLANNING, false, true), sort, from, goals);
    }

    @Override
    public Faring journey(Resident who, WorldPos from, Set<WorldPos> goals) {
        return journey(who, from, goals, Urgency.PLANNING);
    }

    @Override
    public Faring journey(Resident who, WorldPos from, Set<WorldPos> goals, Urgency urgency) {
        Sort sort = sorts.get(who.routeKind());

        return sort == null ? Faring.LATER
            : fare(new Asker(who.routeKind(), urgency, true), sort, from, goals);
    }

    @Override
    public Faring anyoneReaches(Set<WorldPos> goals) {
        if (sorts.isEmpty()) {
            return Faring.LATER;
        }
        Faring said = Faring.NO;
        for (Map.Entry<ResourceLocation, Sort> kind : sorts.entrySet()) {
            Faring answer = fromAnyFoot(kind.getKey(), kind.getValue(), goals);
            if (answer instanceof Faring.Yes) {
                return answer;
            }
            if (answer instanceof Faring.Later) {
                said = Faring.LATER;
            }
        }
        return said;
    }

    /** Is a goal in a component containing an established colony position? */
    public boolean connects(Set<WorldPos> sources, WorldPos goal) {
        for (var kind : sorts.entrySet()) {
            Asker asker = new Asker(kind.getKey(), Urgency.CHECKING, true);
            for (WorldPos source : sources) {
                if (fare(asker, kind.getValue(), source, Set.of(goal)) instanceof Faring.Yes) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Unlike labor's speculative native walks, a district start must have an observed route. */
    public boolean reaches(ServerLevel level, List<Roamer> roamers, Set<WorldPos> sources, WorldPos goal) {
        for (var kind : sorts.entrySet()) {
            Roamer roamer = roamers.stream().filter(candidate -> candidate.kind().equals(kind.getKey()))
                .findFirst().orElse(null);
            Set<WorldPos> starts = new LinkedHashSet<>(feet.getOrDefault(kind.getValue(), List.of()));
            starts.addAll(sources);
            Asker asker = new Asker(kind.getKey(), Urgency.CHECKING, true);
            for (WorldPos start : starts) {
                Faring answer = fare(asker, kind.getValue(), start, Set.of(goal));
                if (!(answer instanceof Faring.Yes yes)) {
                    continue;
                }
                if (!closedAt(start) && !closedAt(goal)
                        && !webs.computeIfAbsent(kind.getValue(), this::weave).hemmedBetween(start, goal)) {
                    return true;
                }
                if (roamer != null && verifiedNativeLegs(level, roamer, start, yes.by())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean verifiedNativeLegs(ServerLevel level, Roamer roamer, WorldPos start, Journey journey) {
        Set<WorldPos> previous = Set.of(start);
        for (Leg leg : journey.legs()) {
            if (leg.hop().isEmpty() && leg.from().isEmpty()) {
                Set<WorldPos> reached = new LinkedHashSet<>();
                for (WorldPos from : previous) {
                    for (WorldPos to : leg.to()) {
                        if (from.equals(to) || Look.nativeWalk(level, roamer, from, to)) {
                            reached.add(to);
                        }
                    }
                }
                if (reached.isEmpty()) {
                    return false;
                }
                previous = reached;
            } else {
                previous = leg.to();
            }
        }
        return true;
    }

    private Faring fromAnyFoot(ResourceLocation kind, Sort sort, Set<WorldPos> goals) {
        List<WorldPos> standing = feet.getOrDefault(sort, List.of());
        if (standing.isEmpty()) {
            return Faring.LATER;
        }
        Faring said = Faring.NO;
        WorldPos waiting = null;
        Asker quiet = new Asker(kind, Urgency.CHECKING, false);
        for (WorldPos foot : standing) {
            Faring answer = fare(quiet, sort, foot, goals);
            if (answer instanceof Faring.Yes) {
                return answer;
            }
            if (answer instanceof Faring.Later) {
                said = Faring.LATER;
                if (waiting == null) {
                    waiting = foot;
                }
            }
        }
        if (waiting != null) {
            fare(new Asker(kind, Urgency.CHECKING, true), sort, waiting, goals);
        }
        return said;
    }

    // Closed work areas have no public waypoints. A walk involving one stays with the body's native navigation,
    // without asking the public graph to learn paths through changing construction geometry.
    private Faring fare(Asker asker, Sort sort, WorldPos from, Set<WorldPos> goals) {
        if (goals.stream().anyMatch(this::impassableAt)) {
            goals = goals.stream().filter(goal -> !impassableAt(goal)).collect(java.util.stream.Collectors.toSet());
            if (goals.isEmpty()) {
                return Faring.NO;
            }
        }
        boolean leaving = closedAt(from);
        Set<WorldPos> walking = new LinkedHashSet<>();
        for (WorldPos goal : goals) {
            if (from.sameRealm(goal) && (leaving || closedAt(goal))) {
                walking.add(goal);
            }
        }
        if (!walking.isEmpty()) {
            boolean near = walking.stream().anyMatch(goal -> from.cell().distSqr(goal.cell()) < (double) NEAR * NEAR);
            if (!near) {
                Faring along = usingPublicWays(asker, sort, from, goals, leaving);
                if (along instanceof Faring.Yes) {
                    return along;
                }
            }
            return Faring.yes(Journey.afoot(walk(from, walking), walking));
        }
        if (leaving || goals.stream().anyMatch(this::closedAt)) {
            return usingPublicWays(asker, sort, from, goals, leaving);
        }
        Faring known = direct(asker, sort, from, goals);
        return known instanceof Faring.No ? throughWork(asker, sort, from, goals) : known;
    }

    // No public way joins ground a work area cuts off, though the way on may lead through that area: a worker left on
    // the outer edge of a stair steps back in through the site. Such a walk too is the body's own.
    private Faring throughWork(Asker asker, Sort sort, WorldPos from, Set<WorldPos> goals) {
        Web web = webs.computeIfAbsent(sort, this::weave);
        Set<WorldPos> walking = new LinkedHashSet<>();
        boolean leaving = false;
        for (WorldPos goal : goals) {
            if (web.hemmedBetween(from, goal)) {
                walking.add(goal);
                leaving |= web.hemmedOutOf(from, goal);
            }
        }
        if (walking.isEmpty()) {
            return Faring.NO;
        }
        if (leaving && walking.stream().allMatch(goal -> from.cell().distSqr(goal.cell()) >= (double) NEAR * NEAR)) {
            Faring along = usingPublicWays(asker, sort, from, walking, true);
            if (along instanceof Faring.Yes) {
                return along;
            }
        }
        return Faring.yes(Journey.afoot(walk(from, walking), walking));
    }

    private boolean impassableAt(WorldPos cell) {
        return closed.stream().anyMatch(one -> one.impassable() && one.holds(cell));
    }

    private boolean closedAt(WorldPos cell) {
        return closed.stream().anyMatch(one -> one.holds(cell));
    }

    // A long approach can use the public network, and a different realm still needs its normal passage.
    // Native navigation joins the existing waypoints to the actual work positions; no boundary points are made.
    private Faring usingPublicWays(Asker asker, Sort sort, WorldPos from, Set<WorldPos> goals, boolean leaving) {
        Web web = webs.computeIfAbsent(sort, this::weave);
        Faring best = Faring.NO;
        long least = Long.MAX_VALUE;
        for (WorldPos goal : goals) {
            // One reverse search accepts every existing public endpoint in the destination's realm, weighted
            // by its native last leg. A disconnected nearest point cannot hide a usable passage farther away.
            Map<Integer, Integer> ends = new LinkedHashMap<>();
            if (closedAt(goal)) {
                for (int vertex : web.in(goal.realm())) {
                    ends.put(vertex, walk(web.cellAt(vertex), Set.of(goal)));
                }
            } else {
                int vertex = web.at(goal);
                if (vertex >= 0) {
                    ends.put(vertex, web.approach(goal, vertex));
                }
            }
            IntArrayList starts = leaving ? web.in(from.realm()) : new IntArrayList();
            if (!leaving && web.at(from) >= 0) {
                starts.add(web.at(from));
            }
            if (ends.isEmpty() || starts.isEmpty()) {
                // Unknown ordinary endpoints may still ask to join the public graph. Never ask it to discover
                // the work area's changing interior.
                WorldPos start = leaving ? web.nearest(from).orElse(null) : from;
                WorldPos end = closedAt(goal) ? web.nearest(goal).orElse(null) : goal;
                if (start != null && end != null) {
                    Faring answer = direct(new Asker(asker.kind(), asker.urgency(), asker.noting()), sort,
                        start, Set.of(end));
                    if (answer instanceof Faring.Later && best instanceof Faring.No) {
                        best = Faring.LATER;
                    }
                }
                continue;
            }
            web.backwards();
            Field field = new Field(web, asker.kind(), ends, at, true);
            int chosen = -1;
            long shortest = Long.MAX_VALUE;
            for (int vertex : starts) {
                if (!field.reaches(vertex)) {
                    continue;
                }
                int extra = leaving ? walk(from, Set.of(web.cellAt(vertex))) : web.approach(from, vertex);
                long ticks = (long) extra + field.ticks(vertex);
                if (ticks < shortest) {
                    shortest = ticks;
                    chosen = vertex;
                }
            }
            if (chosen < 0) {
                continue;
            }
            WorldPos start = leaving ? web.cellAt(chosen) : from;
            WorldPos end = closedAt(goal) ? web.cellAt(field.goal(chosen)) : goal;
            Faring answer = direct(new Asker(asker.kind(), asker.urgency(), asker.noting()), sort, start, Set.of(end));
            if (answer instanceof Faring.Yes yes) {
                Journey by = yes.by();
                long extra = (long) walk(from, Set.of(start)) + walk(end, Set.of(goal));
                long ticks = (long) by.ticks() + extra;
                if (ticks < least) {
                    List<Leg> legs = new ArrayList<>();
                    if (!start.equals(from)) {
                        legs.add(Leg.afoot(Set.of(start)));
                    }
                    legs.addAll(by.legs());
                    if (!end.equals(goal)) {
                        legs.add(Leg.afoot(Set.of(goal)));
                    }
                    best = Faring.yes(new Journey(ticksOf((long) by.walkTicks() + extra), by.rideTicks(),
                        asker.reckoning() ? List.of() : legs));
                    least = ticks;
                }
            } else if (answer instanceof Faring.Later && best instanceof Faring.No) {
                best = Faring.LATER;
            }
        }
        return best;
    }

    private static int walk(WorldPos from, Set<WorldPos> to) {
        int best = Integer.MAX_VALUE;
        for (WorldPos one : to) {
            best = Math.min(best, Waypoints.Net.ticks(from.cell(), one.cell()));
        }
        return best == Integer.MAX_VALUE ? 0 : best;
    }

    private Faring direct(Asker asker, Sort sort, WorldPos from, Set<WorldPos> goals) {
        ResourceLocation kind = asker.kind();
        if (goals.isEmpty()) {

            return Faring.NO;
        }
        Web web = webs.computeIfAbsent(sort, this::weave);
        if (asker.reckoning()) {
            return reckoned(web, kind, from, goals);
        }
        List<WorldPos> live = new ArrayList<>(goals.size());
        for (WorldPos goal : goals) {
            if (goal.equals(from)) {
                return Faring.yes(Journey.afoot(0, Set.of(goal)));
            }
            if (!web.shutBetween(from, goal)) {
                live.add(goal);
            }
        }
        if (live.isEmpty()) {
            return Faring.NO;
        }
        int start = web.at(from);
        if (start < 0) {
            PathfindingLoad.laterOff();
            return later(asker, web, from, live);
        }
        int approachFrom = web.approach(from, start);
        IntArrayList ends = new IntArrayList();
        List<WorldPos> landings = new ArrayList<>();
        for (WorldPos goal : live) {
            int id = web.at(goal);
            if (id == start) {
                return Faring.yes(new Journey(Waypoints.Net.ticks(from.cell(), goal.cell()), 0,
                    List.of(Leg.afoot(from, Set.of(goal)))));
            }
            if (id >= 0 && web.joined(start, id)) {
                ends.add(id);
                landings.add(goal);
            }
        }
        if (ends.isEmpty()) {
            PathfindingLoad.laterApart();
            return later(asker, web, from, live);
        }

        Arrival arrived = route(web, kind, start, ends, at + approachFrom);
        if (arrived == null) {
            return later(asker, web, from, live);
        }
        WorldPos landed = landings.get(arrived.which());
        if (asker.noting()) {
            trodden.note(kind, from.realm(), web.cellsIn(from.realm(), arrived.along()));
        }
        int approach = approachFrom + web.approach(landed, ends.getInt(arrived.which()));
        return Faring.yes(new Journey(ticksOf(arrived.walked() + approach),
            ticksOf(arrived.ridden()), legs(web, arrived, from, live, landed.realm())));
    }

    // The journey to the nearest of the goals as the ways to each are known, with no legs: the same answer for
    // every place asked from, so what is found out for one asker serves the rest.
    private Faring reckoned(Web web, ResourceLocation kind, WorldPos from, Set<WorldPos> goals) {
        boolean open = false;
        for (WorldPos goal : goals) {
            if (goal.equals(from)) {
                return Faring.yes(Journey.afoot(0, Set.of(goal)));
            }
            open |= !web.shutBetween(from, goal);
        }
        if (!open) {
            return Faring.NO;
        }
        int start = web.at(from);
        if (start < 0) {
            return Faring.LATER;
        }
        int approachFrom = web.approach(from, start);
        long least = Long.MAX_VALUE;
        int ridden = 0;
        WorldPos landed = null;
        for (WorldPos goal : goals) {
            if (web.shutBetween(from, goal)) {
                continue;
            }
            int id = web.at(goal);
            long whole;
            int riding = 0;
            if (id == start) {
                whole = Waypoints.Net.ticks(from.cell(), goal.cell());
            } else if (id >= 0 && web.joined(start, id)) {
                Field field = web.field(kind, id, at);
                if (!field.reaches(start)) {
                    continue;
                }
                whole = (long) approachFrom + field.ticks(start) + web.approach(goal, id);
                riding = field.ridden(start);
            } else {
                continue;
            }
            if (whole < least) {
                least = whole;
                ridden = riding;
                landed = goal;
            }
        }
        if (landed == null) {
            return Faring.LATER;
        }
        return Faring.yes(new Journey(ticksOf(least - ridden), ridden, List.of()));
    }

    private static List<Leg> legs(Web web, Arrival arrived, WorldPos from, List<WorldPos> live,
                                  Realm ending) {
        int[] path = arrived.path();
        List<Leg> walked = new ArrayList<>(path.length + 1);
        WorldPos previous = from;
        Crossing landed = null;
        for (int at = 0; at < path.length; at++) {
            Crossing via = arrived.via()[at];
            if (via != null) {
                // Boarded from whichever footing the walk reached: the walk goes to any of them, and the ride is caught
                // standing on one.
                Set<WorldPos> footings = via.hop().boarding().cells();
                while (!walked.isEmpty() && walked.get(walked.size() - 1).passing()
                        && footings.contains(walked.get(walked.size() - 1).to().iterator().next())) {
                    previous = walked.remove(walked.size() - 1).from().orElse(from);
                }
                walked.add(Leg.afoot(previous, footings));
                Hop hop = via.hop();
                walked.add(Leg.aboard(new Hop(hop.service(), hop.boarding(), hop.landing(),
                    hop.fare().boardingAt(arrived.boardAt()[at]))));
                landed = via;
                continue;
            }
            if (web.aboard(path[at])) {
                continue;
            }
            WorldPos here = web.cellAt(path[at]);
            // Set down on the landing: the walk on starts from the footing the plan left by.
            if (landed != null && landed.hop().landing().cells().contains(here)) {
                previous = here;
                continue;
            }
            landed = null;
            if (!here.equals(previous)) {
                walked.add(Leg.through(previous, here));
                previous = here;
            }
        }
        Set<WorldPos> last = new LinkedHashSet<>();
        for (WorldPos goal : live) {
            if (goal.realm().equals(ending)) {
                last.add(goal);
            }
        }
        walked.add(Leg.afoot(previous, last));
        return walked;
    }

    // A way not known yet is asked for. Near, or with no ways laid at all, that is the walk itself. Far, each end that
    // stands off the ways is joined to the nearest point of them; ends on the ways but in pieces apart are left to the
    // roaming that grows loose pieces into the rest. Which way is best then (afoot, or by a ride) is the route's to say.
    private Faring later(Asker asker, Web web, WorldPos asking, Collection<WorldPos> goals) {
        if (!asker.noting()) {
            return Faring.LATER;
        }
        double crow = Double.MAX_VALUE;
        boolean goalsOff = true;
        for (WorldPos goal : goals) {
            if (goal.sameRealm(asking)) {
                crow = Math.min(crow, asking.cell().distSqr(goal.cell()));
            }
            goalsOff &= web.at(goal) < 0;
        }
        if (crow < (double) NEAR * NEAR || web.size() == 0) {
            asked.note(asker.kind(), asking, goals, asker.urgency());
            return Faring.LATER;
        }
        if (web.at(asking) < 0) {
            web.nearest(asking).ifPresent(on -> asked.note(asker.kind(), asking, Set.of(on), asker.urgency()));
        }
        if (goalsOff) {
            WorldPos nearest = null;
            double best = Double.MAX_VALUE;
            for (WorldPos goal : goals) {
                WorldPos on = web.nearest(goal).orElse(null);
                if (on != null && on.cell().distSqr(goal.cell()) < best) {
                    best = on.cell().distSqr(goal.cell());
                    nearest = on;
                }
            }
            if (nearest != null) {
                asked.note(asker.kind(), nearest, goals, asker.urgency());
            }
        }
        return Faring.LATER;
    }

    // boardAt[k] is when the walk reaches the crossing taken at path[k]: the run of it the plan has caught.
    private record Arrival(int which, int[] path, Crossing[] via, long[] boardAt, IntArrayList along, long walked,
                           long ridden) {
    }

    private static Arrival route(Web web, ResourceLocation kind, int start, IntArrayList goals,
                                 long began) {
        return route(web, kind, start, goals, began, true);
    }

    private static Arrival route(Web web, ResourceLocation kind, int start, IntArrayList goals,
                                 long began, boolean counting) {
        return route(web, kind, start, goals, began, counting, null);
    }

    // Estimates keep every goal's arrival; a journey stops at the first.
    private static Arrival route(Web web, ResourceLocation kind, int start, IntArrayList goals,
                                 long began, boolean counting, Arrival[] arrivals) {
        if (goals.isEmpty()) {
            return null;
        }
        int remaining = goals.size();
        int count = web.size();
        long[] best = new long[count];
        int[] cameFrom = new int[count];
        Crossing[] cameOn = new Crossing[count];
        Arrays.fill(best, Long.MAX_VALUE);
        Arrays.fill(cameFrom, -1);
        best[start] = began;
        PriorityQueue<long[]> open = new PriorityQueue<>(Comparator.comparingLong(step -> step[1]));
        open.add(new long[] {start, began});
        boolean fareGone = false;
        boolean barred = false;
        while (!open.isEmpty()) {
            long[] step = open.poll();
            int here = (int) step[0];
            if (step[1] > best[here]) {
                continue;
            }
            int which = goals.indexOf(here);
            if (which >= 0) {
                Arrival arrival = arrival(here, which, began, best, cameFrom, cameOn);
                if (arrivals == null) {
                    return arrival;
                }
                if (arrivals[which] == null) {
                    arrivals[which] = arrival;
                    remaining--;
                }
                if (remaining == 0) {
                    return null;
                }
            }
            boolean riding = web.aboard(here);
            if (!riding) {
                int tract = web.tractOf(here);
                Waypoints.Net net = web.netAt(tract);
                int local = here - web.offsetAt(tract);
                for (int edge = net.head()[local]; edge < net.head()[local + 1]; edge++) {
                    int next = web.offsetAt(tract) + net.to()[edge];
                    long arrives = best[here] + net.cost()[edge];
                    if (arrives < best[next]) {
                        best[next] = arrives;
                        cameFrom[next] = here;
                        cameOn[next] = null;
                        open.add(new long[] {next, arrives});
                    }
                }
            }
            for (int edge = web.hopHead()[here]; edge < web.hopHead()[here + 1]; edge++) {
                Crossing crossing = web.hopBy()[edge];
                int next = web.hopTo()[edge];
                // Off the train onto any footing of the landing, as it arrives.
                if (riding) {
                    if (best[here] < best[next]) {
                        best[next] = best[here];
                        cameFrom[next] = here;
                        cameOn[next] = null;
                        open.add(new long[] {next, best[here]});
                    }
                    continue;
                }
                if (Participations.between(kind, Stake.passage(crossing.passage()))
                    == Participation.NONE) {
                    barred = true;
                    continue;
                }
                OptionalLong arrives = crossing.hop().fare().arriveBy(best[here]);
                if (arrives.isEmpty()) {
                    fareGone = true;
                    continue;
                }
                if (arrives.getAsLong() < best[next]) {
                    best[next] = arrives.getAsLong();
                    cameFrom[next] = here;
                    cameOn[next] = crossing;
                    open.add(new long[] {next, arrives.getAsLong()});
                }
            }
        }
        if (counting) {
            PathfindingLoad.laterUnrouted(fareGone, barred);
        }
        return null;
    }

    private static Arrival arrival(int goal, int which, long began, long[] best, int[] cameFrom, Crossing[] cameOn) {
        IntArrayList along = new IntArrayList();
        List<Crossing> on = new ArrayList<>();
        LongArrayList reached = new LongArrayList();
        long riding = 0L;
        for (int at = goal; ; at = cameFrom[at]) {
            along.add(at);
            on.add(cameOn[at]);
            reached.add(cameOn[at] == null ? -1L : best[cameFrom[at]]);
            if (cameFrom[at] < 0) {
                break;
            }
            if (cameOn[at] != null) {

                riding += best[at] - best[cameFrom[at]];
            }
        }
        int[] path = new int[along.size()];
        Crossing[] via = new Crossing[along.size()];
        long[] boardAt = new long[along.size()];
        for (int at = 0; at < path.length; at++) {
            path[at] = along.getInt(path.length - 1 - at);
            via[at] = on.get(path.length - 1 - at);
            boardAt[at] = reached.getLong(path.length - 1 - at);
        }
        long whole = best[goal] - began;
        return new Arrival(which, path, via, boardAt, along, whole - riding, riding);
    }

    private static int ticksOf(long ticks) {
        return (int) net.minecraft.util.Mth.clamp(ticks, 0L, Integer.MAX_VALUE);
    }

    private Web weave(Sort sort) {
        List<Realm> realms = new ArrayList<>();
        List<Waypoints.Net> held = new ArrayList<>();
        for (Map.Entry<Tract, Waypoints.Net> one : nets.entrySet()) {
            if (one.getKey().sort().equals(sort) && one.getValue().cells().length > 0) {
                realms.add(one.getKey().realm());
                held.add(one.getValue());
            }
        }
        return new Web(realms, held, crossings);
    }

    // How far every place on the ways is from one point of them, found out from that point backwards and only as
    // far as has been asked: asked of a place further off, it goes on from where it stopped. A ride counts what it
    // took when the ways were laid out, whenever it is caught.
    private static final class Field {

        private final Web web;
        private final ResourceLocation kind;
        private final long at;
        private final int[] ticks;
        private final int[] ridden;
        private final int[] goals;
        private final java.util.BitSet found;
        private final it.unimi.dsi.fastutil.longs.LongHeapPriorityQueue open =
            new it.unimi.dsi.fastutil.longs.LongHeapPriorityQueue();

        Field(Web web, ResourceLocation kind, int goal, long at) {
            this(web, kind, Map.of(goal, 0), at, false);
        }

        Field(Web web, ResourceLocation kind, Map<Integer, Integer> ends, long at, boolean trackGoals) {
            this.web = web;
            this.kind = kind;
            this.at = at;
            this.ticks = new int[web.size()];
            this.ridden = new int[web.size()];
            this.goals = trackGoals ? new int[web.size()] : null;
            this.found = new java.util.BitSet(web.size());
            Arrays.fill(ticks, Integer.MAX_VALUE);
            ends.forEach((goal, cost) -> {
                ticks[goal] = cost;
                if (goals != null) {
                    goals[goal] = goal;
                }
                open.enqueue((long) cost << 32 | goal);
            });
        }

        synchronized boolean reaches(int from) {
            while (!found.get(from)) {
                if (open.isEmpty()) {
                    return false;
                }
                long step = open.dequeueLong();
                int here = (int) step;
                if (found.get(here) || (int) (step >>> 32) > ticks[here]) {
                    continue;
                }
                found.set(here);
                web.before(here, kind, at, this);
            }
            return true;
        }

        synchronized int ticks(int from) {
            return ticks[from];
        }

        synchronized int ridden(int from) {
            return ridden[from];
        }

        int goal(int from) {
            return goals[from];
        }

        // `from` leads on to `to`, already found, in `cost` ticks, `riding` of them aboard.
        void leads(int from, int to, long cost, long riding) {
            long whole = ticks[to] + cost;
            if (whole < ticks[from]) {
                ticks[from] = (int) whole;
                ridden[from] = (int) (ridden[to] + riding);
                if (goals != null) {
                    goals[from] = goals[to];
                }
                open.enqueue(whole << 32 | from);
            }
        }
    }

    private static final class Web {

        // How many fields the web keeps before it forgets them all.
        private static final int MOST_FIELDS = 1_024;

        private record Toward(ResourceLocation kind, int goal) {
        }

        private final Map<Toward, Field> fields = new ConcurrentHashMap<>();
        // The ways backwards, laid out when first asked for: what leads on to each point afoot, and by a ride.
        private int[] backHead;
        private int[] backFrom;
        private int[] backCost;
        private int[] hopBackHead;
        private int[] hopBackFrom;
        private Crossing[] hopBackBy;

        Field field(ResourceLocation kind, int goal, long at) {
            Toward toward = new Toward(kind, goal);
            Field field = fields.get(toward);
            if (field == null) {
                backwards();
                if (fields.size() >= MOST_FIELDS) {
                    fields.clear();
                }
                field = fields.computeIfAbsent(toward, key -> new Field(this, kind, goal, at));
            }
            return field;
        }

        private synchronized void backwards() {
            if (backHead != null) {
                return;
            }
            int total = size();
            int[] head = new int[real + 1];
            int links = 0;
            for (int tract = 0; tract < nets.length; tract++) {
                for (int to : nets[tract].to()) {
                    head[offset[tract] + to + 1]++;
                    links++;
                }
            }
            for (int vertex = 0; vertex < real; vertex++) {
                head[vertex + 1] += head[vertex];
            }
            int[] cursor = head.clone();
            int[] from = new int[links];
            int[] cost = new int[links];
            for (int tract = 0; tract < nets.length; tract++) {
                Waypoints.Net net = nets[tract];
                for (int local = 0; local < net.cells().length; local++) {
                    for (int edge = net.head()[local]; edge < net.head()[local + 1]; edge++) {
                        int slot = cursor[offset[tract] + net.to()[edge]]++;
                        from[slot] = offset[tract] + local;
                        cost[slot] = net.cost()[edge];
                    }
                }
            }
            int[] hopHeadBack = new int[total + 1];
            for (int to : hopTo) {
                hopHeadBack[to + 1]++;
            }
            for (int vertex = 0; vertex < total; vertex++) {
                hopHeadBack[vertex + 1] += hopHeadBack[vertex];
            }
            int[] hopCursor = hopHeadBack.clone();
            int[] hopFrom = new int[hopTo.length];
            Crossing[] hopBy = new Crossing[hopTo.length];
            for (int vertex = 0; vertex < total; vertex++) {
                for (int edge = hopHead[vertex]; edge < hopHead[vertex + 1]; edge++) {
                    int slot = hopCursor[hopTo[edge]]++;
                    hopFrom[slot] = vertex;
                    hopBy[slot] = this.hopBy[edge];
                }
            }
            backFrom = from;
            backCost = cost;
            hopBackHead = hopHeadBack;
            hopBackFrom = hopFrom;
            hopBackBy = hopBy;
            backHead = head;
        }

        // Tells the field every point that leads straight on to `here`: afoot, off a ride onto its landing, or
        // onto a ride from its boarding, for those of `kind` it carries.
        void before(int here, ResourceLocation kind, long at, Field field) {
            boolean riding = aboard(here);
            if (!riding) {
                for (int edge = backHead[here]; edge < backHead[here + 1]; edge++) {
                    field.leads(backFrom[edge], here, backCost[edge], 0L);
                }
            }
            for (int edge = hopBackHead[here]; edge < hopBackHead[here + 1]; edge++) {
                int from = hopBackFrom[edge];
                if (!riding) {
                    field.leads(from, here, 0L, 0L);
                    continue;
                }
                Crossing crossing = hopBackBy[edge];
                if (Participations.between(kind, Stake.passage(crossing.passage())) == Participation.NONE) {
                    continue;
                }
                OptionalLong arrives = crossing.hop().fare().arriveBy(at);
                if (arrives.isPresent()) {
                    long took = Math.max(0L, arrives.getAsLong() - at);
                    field.leads(from, here, took, took);
                }
            }
        }

        private final Map<Realm, Integer> tracts = new LinkedHashMap<>();
        private final List<Realm> realms;
        private final Waypoints.Net[] nets;
        private final int[] offset;
        private int[] part;
        private final int real;
        private final int[] hopHead;
        private final int[] hopTo;
        private final Crossing[] hopBy;

        Web(List<Realm> realms, List<Waypoints.Net> held, List<Crossing> crossings) {
            this.nets = held.toArray(new Waypoints.Net[0]);
            this.realms = List.copyOf(realms);
            this.offset = new int[nets.length + 1];
            for (int at = 0; at < realms.size(); at++) {
                tracts.put(realms.get(at), at);
                offset[at + 1] = offset[at] + nets[at].cells().length;
            }
            int count = offset[nets.length];
            this.part = new int[count];
            for (int tract = 0; tract < nets.length; tract++) {
                int[] apart = nets[tract].part();
                for (int local = 0; local < apart.length; local++) {
                    part[offset[tract] + local] = offset[tract] + apart[local];
                }
            }
            // Each ride is a vertex of its own, "aboard", standing on no cell: any of the boarding footings leads on to
            // it (timed by the fare) and it leads on to every landing footing. Nothing walks through it.
            IntArrayList from = new IntArrayList();
            IntArrayList to = new IntArrayList();
            List<Crossing> by = new ArrayList<>();
            int aboard = count;
            for (Crossing crossing : crossings) {
                IntArrayList on = vertices(crossing.hop().boarding().cells());
                IntArrayList off = vertices(crossing.hop().landing().cells());
                if (on.isEmpty() || off.isEmpty()) {

                    continue;
                }
                for (int at = 0; at < on.size(); at++) {
                    from.add(on.getInt(at));
                    to.add(aboard);
                    by.add(crossing);
                }
                for (int at = 0; at < off.size(); at++) {
                    from.add(aboard);
                    to.add(off.getInt(at));
                    by.add(crossing);
                }
                aboard++;
            }
            this.real = count;
            int total = aboard;
            int[] joined = Arrays.copyOf(part, total);
            for (int vertex = count; vertex < total; vertex++) {
                joined[vertex] = vertex;
            }
            for (int edge = 0; edge < from.size(); edge++) {
                Waypoints.join(joined, from.getInt(edge), to.getInt(edge));
            }
            this.part = joined;
            int laid = from.size();
            this.hopHead = new int[total + 1];
            for (int edge = 0; edge < laid; edge++) {
                hopHead[from.getInt(edge) + 1]++;
            }
            for (int vertex = 0; vertex < total; vertex++) {
                hopHead[vertex + 1] += hopHead[vertex];
            }
            int[] cursor = hopHead.clone();
            this.hopTo = new int[laid];
            this.hopBy = new Crossing[laid];
            for (int edge = 0; edge < laid; edge++) {
                int at = cursor[from.getInt(edge)]++;
                hopTo[at] = to.getInt(edge);
                hopBy[at] = by.get(edge);
            }
            for (int vertex = 0; vertex < total; vertex++) {
                part[vertex] = Waypoints.root(part, vertex);
            }
        }

        // The vertices standing on these cells, each once.
        private IntArrayList vertices(Set<WorldPos> cells) {
            IntArrayList found = new IntArrayList();
            it.unimi.dsi.fastutil.ints.IntOpenHashSet seen = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();
            for (WorldPos cell : cells) {
                int vertex = at(cell);
                if (vertex >= 0 && seen.add(vertex)) {
                    found.add(vertex);
                }
            }
            return found;
        }

        // Whether the vertex is a ride under way rather than a cell.
        boolean aboard(int vertex) {
            return vertex >= real;
        }

        int size() {
            return hopHead.length - 1;
        }

        int[] hopHead() {
            return hopHead;
        }

        int[] hopTo() {
            return hopTo;
        }

        Crossing[] hopBy() {
            return hopBy;
        }

        int at(WorldPos where) {
            Integer tract = tracts.get(where.realm());
            if (tract == null) {
                return -1;
            }
            int local = nets[tract].near(where.cell().asLong());
            return local < 0 ? -1 : offset[tract] + local;
        }

        WorldPos cellAt(int vertex) {
            int tract = tractOf(vertex);
            return new WorldPos(realms.get(tract), BlockPos.of(nets[tract].cells()[vertex - offset[tract]]));
        }

        LongArrayList cellsIn(Realm realm, IntArrayList along) {
            Integer tract = tracts.get(realm);
            if (tract == null) {
                return LongArrayList.of();
            }
            int from = offset[tract];
            int until = offset[tract + 1];
            LongArrayList cells = new LongArrayList(along.size());
            for (int at = 0; at < along.size(); at++) {
                int vertex = along.getInt(at);
                if (vertex >= from && vertex < until) {
                    cells.add(nets[tract].cells()[vertex - from]);
                }
            }
            return cells;
        }

        int tractOf(int vertex) {
            int found = Arrays.binarySearch(offset, vertex);
            return found >= 0 ? found : -found - 2;
        }

        Waypoints.Net netAt(int tract) {
            return nets[tract];
        }

        int offsetAt(int tract) {
            return offset[tract];
        }

        boolean joined(int from, int to) {
            return from >= 0 && to >= 0 && part[from] == part[to];
        }

        int approach(WorldPos where, int vertex) {
            int tract = tractOf(vertex);
            return nets[tract].approach(where.cell(), vertex - offset[tract]);
        }

        BlockPos pieceCell(int vertex) {
            int tract = tractOf(vertex);
            return nets[tract].pieceCell(vertex - offset[tract]);
        }

        private IntArrayList in(Realm realm) {
            IntArrayList vertices = new IntArrayList();
            Integer tract = tracts.get(realm);
            if (tract != null) {
                for (int vertex = offset[tract]; vertex < offset[tract + 1]; vertex++) {
                    vertices.add(vertex);
                }
            }
            return vertices;
        }

        // The point of the ways nearest a place, in its own realm.
        Optional<WorldPos> nearest(WorldPos where) {
            Integer tract = tracts.get(where.realm());
            if (tract == null) {
                return Optional.empty();
            }
            long[] cells = nets[tract].cells();
            long found = 0L;
            double best = Double.MAX_VALUE;
            for (long cell : cells) {
                double apart = where.cell().distSqr(BlockPos.of(cell));
                if (apart < best) {
                    best = apart;
                    found = cell;
                }
            }
            return best == Double.MAX_VALUE ? Optional.empty() : Optional.of(new WorldPos(where.realm(), BlockPos.of(found)));
        }

        boolean shutBetween(WorldPos from, WorldPos to) {
            Integer tract = tracts.get(from.realm());
            return tract != null && from.sameRealm(to)
                && nets[tract].shutBetween(from.cell(), to.cell());
        }

        boolean hemmedOutOf(WorldPos from, WorldPos to) {
            Integer tract = tracts.get(from.realm());
            return tract != null && from.sameRealm(to) && nets[tract].hemmedOutOf(from.cell(), to.cell());
        }

        boolean hemmedBetween(WorldPos from, WorldPos to) {
            Integer tract = tracts.get(from.realm());
            return tract != null && from.sameRealm(to) && nets[tract].hemmedBetween(from.cell(), to.cell());
        }
    }
}

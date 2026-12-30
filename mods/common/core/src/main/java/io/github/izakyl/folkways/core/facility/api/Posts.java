package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.facility.api.control.Control;
import io.github.izakyl.folkways.core.facility.api.control.ControlRef;
import io.github.izakyl.folkways.core.facility.api.control.PostKey;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Doings;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.work.api.Tenure;
import io.github.izakyl.folkways.core.work.api.WorkEffort;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Server-thread resolution, staffing requests and occupancy of duty places. */
public final class Posts {

    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-facility");

    @FunctionalInterface
    public interface Source {
        Collection<Post> resolve(ServerLevel level, Colony colony);
    }

    /** Names the posts meant for a resident, asked every cycle while the resident is about. */
    @FunctionalInterface
    public interface Appointer {
        List<Appointment> appoint(Colony colony, Worker who, ColonyView view);
    }

    private record Appointing(ResourceLocation owner, Appointer source) {
    }

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();
    private static final List<Appointing> APPOINTERS = new CopyOnWriteArrayList<>();
    private final Colony colony;
    private final Map<PostKey, Duty> duties = new HashMap<>();
    private final Map<PostKey, Integer> requests = new HashMap<>();
    private final Map<PostKey, Integer> engaged = new HashMap<>();
    private final Map<Object, Duty> leases = new HashMap<>();

    Posts(Colony colony) {
        this.colony = colony;
    }

    public static Optional<Posts> of(Colony colony) {
        return DefinedFacilities.of(colony).map(DefinedFacilities::posts);
    }

    static boolean hasSources() {
        return !SOURCES.isEmpty();
    }

    public static void register(Source source) {
        SOURCES.add(source);
    }

    public static void appoint(ResourceLocation owner, Appointer source) {
        APPOINTERS.add(new Appointing(owner, source));
    }

    /** The posts sources appoint this resident to, who takes them without the plan choosing anyone. */
    public List<Appointment> appointments(Body body, Worker who, ColonyView view) {
        List<Appointment> found = new ArrayList<>();
        for (Appointing one : APPOINTERS) {
            if (Participations.between(body.kind().id(), Stake.urge(one.owner())) == Participation.NONE) {
                continue;
            }
            try {
                found.addAll(one.source().appoint(colony, who, view));
            } catch (RuntimeException | LinkageError broken) {
                LOGGER.error("{} failed appointing to its posts", one.owner(), broken);
            }
        }
        return List.copyOf(found);
    }

    /**
     * The post the resident was found in and does not hold yet, if any. Off duty they take it only to finish what
     * leaving at once would break off.
     */
    public Optional<Tenure> foundIn(ServerLevel level, Body body, boolean onDuty) {
        return duties.values().stream().filter(duty -> duty.occupant == null && duty.level == level
                && duty.worker().filter(body.id()::equals).isPresent()
                && duty.post.requirement().map(trade -> body.licences().trade(trade).filter(body.licences()::allows)
                    .isPresent()).orElse(true)
                && duty.readiness(level).isReady() && duty.admits(level, body.mob())
                && (onDuty || !duty.post.station().atStoppingPoint(level, duty.post, body.mob())))
            .<Tenure>map(duty -> duty).findFirst();
    }

    /**
     * The facility's declared posts, then every source's post that covers at least one control the facility names.
     * Posts of other facilities and integrations stay out of its routines.
     */
    public List<Post> resolve(ServerLevel level, FacilityDefinition facility) {
        if (facility.posts().isEmpty() && SOURCES.isEmpty()) {
            return List.of();
        }
        var controls = facility.resolve(level);
        var declared = declared(level, facility, controls);
        if (SOURCES.isEmpty() || controls.isEmpty()) {
            return declared;
        }
        List<Post> posts = new ArrayList<>(declared);
        posts.addAll(covering(level, sourced(level), controls));
        return List.copyOf(posts);
    }

    List<Post> sourced(ServerLevel level) {
        List<Post> found = new ArrayList<>();
        SOURCES.forEach(source -> found.addAll(source.resolve(level, colony)));
        return found;
    }

    static List<Post> covering(ServerLevel level, List<Post> sourced, Map<String, Control> controls) {
        if (sourced.isEmpty() || controls.isEmpty()) {
            return List.of();
        }
        var refs = controls.values().stream().map(Control::ref).distinct().toList();
        return sourced.stream().filter(post -> refs.stream().anyMatch(ref -> post.covers(level, ref))).toList();
    }

    static List<Post> declared(ServerLevel level, FacilityDefinition facility) {
        return facility.posts().isEmpty() ? List.of() : declared(level, facility, facility.resolve(level));
    }

    static List<Post> declared(ServerLevel level, FacilityDefinition facility, Map<String, Control> controls) {
        return facility.posts().entrySet().stream().sorted(Map.Entry.comparingByKey()).flatMap(entry -> {
            var definition = entry.getValue();
            var refs = definition.controls().stream().map(controls::get).filter(java.util.Objects::nonNull)
                .map(Control::ref).collect(Collectors.toUnmodifiableSet());
            return definition.resolve(level, facility, entry.getKey(), refs).stream();
        }).toList();
    }

    public Optional<Worker> occupant(ServerLevel level, Post post) {
        return occupant(level, post.key(), post.station().leaseKey(post))
            .filter(worker -> post.station().present(level, post, worker.body()));
    }

    public Optional<Worker> occupant(ServerLevel level, PostKey key, Object leaseKey) {
        var duty = leases.get(leaseKey);
        if (duty == null || !duty.post.key().equals(key) || !duty.readiness(level).isReady() || colony.isSuspended(duty.id())) {
            return Optional.empty();
        }
        return Optional.ofNullable(duty.occupant).filter(worker -> duty.retained.stream().allMatch(Lease::open)
            && worker.body().isAlive() && worker.body().level() == level
            && duty.post.station().present(level, duty.post, worker.body()));
    }

    public boolean staffed(ServerLevel level, Post post) {
        return occupant(level, post).isPresent();
    }

    /** The facility's posts that cover the control, staffed or not. */
    public List<Post> covering(ServerLevel level, FacilityDefinition facility, ControlRef control) {
        return resolve(level, facility).stream().filter(post -> post.covers(level, control)).toList();
    }

    public Optional<Post> coveringPost(ServerLevel level, FacilityDefinition facility, ControlRef control) {
        return resolve(level, facility).stream().filter(post -> post.covers(level, control))
            .filter(post -> staffed(level, post)).findFirst();
    }

    boolean requested(Post post) {
        return requests.containsKey(post.key());
    }

    /** The request remains active until its caller runs the returned release action. */
    public Runnable request(PostKey key) {
        return counted(requests, key);
    }

    private static Runnable counted(Map<PostKey, Integer> counts, PostKey key) {
        counts.merge(key, 1, Integer::sum);
        return new Runnable() {
            private boolean open = true;

            @Override
            public void run() {
                if (open) {
                    counts.computeIfPresent(key, (ignored, count) -> count == 1 ? null : count - 1);
                    open = false;
                }
            }
        };
    }

    /**
     * What the post's occupant is carrying out, and stays for, until the caller runs the returned release action.
     * Unlike a {@link #request}, it does not ask for an occupant.
     */
    public Runnable engage(PostKey key) {
        return counted(engaged, key);
    }

    /** Whether the post's occupant is about to go and takes on nothing new. */
    boolean leaving(Post post) {
        Duty duty = leases.get(post.station().leaseKey(post));
        return duty != null && duty.leaving && duty.post.key().equals(post.key());
    }

    public Tenure duty(Post post, BooleanSupplier demanded) {
        return new Duty(post, demanded);
    }

    /** Release a station that its incumbent has left while the runner still owns the duty. */
    public void release(Post post) {
        Duty duty = leases.get(post.station().leaseKey(post));
        if (duty != null && duty.post.key().equals(post.key())) {
            duty.release();
        }
    }

    /**
     * Offers every post that is wanted: a standing post unless its crew was let go, any post its crew was called to,
     * and any post a run asks for.
     */
    void refresh(Map<ServerLevel, List<Post>> available, Set<PostKey> called,
            Set<PostKey> dismissed) {
        Map<PostKey, Post> desired = new LinkedHashMap<>();
        Map<PostKey, ServerLevel> worlds = new HashMap<>();
        Map<PostKey, Post> unwanted = new HashMap<>();
        for (var entry : available.entrySet()) {
            ServerLevel level = entry.getKey();
            for (Post post : entry.getValue()) {
                if (post.demand().staffing() == Post.Staffing.STANDING && !dismissed.contains(post.key())
                        || called.contains(post.key()) || requests.containsKey(post.key())) {
                    desired.putIfAbsent(post.key(), post);
                    worlds.putIfAbsent(post.key(), level);
                } else {
                    unwanted.putIfAbsent(post.key(), post);
                    worlds.putIfAbsent(post.key(), level);
                }
            }
        }
        for (Duty duty : List.copyOf(duties.values())) {
            var next = desired.get(duty.post.key());
            // Whoever holds a post that is there but no longer wanted leaves once that breaks nothing off.
            duty.withdrawn = next == null;
            if (next == null && duty.occupant != null) {
                next = unwanted.get(duty.post.key());
            }
            // An occupant keeps its place while the footings around it change, as a seat's do when a block beside
            // it changes; a vacant duty is offered again so it approaches the current footings.
            if (next == null || worlds.get(next.key()) != duty.level
                    || !next.station().leaseKey(next).equals(duty.post.station().leaseKey(duty.post))
                    || duty.occupant == null && (!next.stance().equals(duty.post.stance())
                        || !next.station().worker().equals(duty.post.station().worker()))) {
                withdraw(duty.post.key());
            } else {
                duty.post = next;
            }
        }
        desired.forEach((key, post) -> {
            if (!post.demand().urgent()) {
                offer(worlds.get(key), post);
            }
        });
    }

    /** Publish work immediately when a source is notified of a station loading. */
    public UUID offer(ServerLevel level, Post post) {
        var key = post.key();
        Duty existing = duties.get(key);
        if (existing != null) {
            return existing.id();
        }
        Duty duty = new Duty(post, () -> duties.containsKey(key));
        duty.level = level;
        duties.put(key, duty);
        // The plan finds somebody for the post; whoever is already in it takes it as they are.
        if (duty.worker().isEmpty()) {
            colony.submit(duty.spec.owner(), level.dimension(), Grown.of(duty).atFacility(duty.post.key().owner()),
                (id, ending) -> level.getServer().execute(() -> {
                    if (duty.occupant == null) {
                        duties.remove(key, duty);
                    }
                }));
        }
        return duty.id();
    }

    /** The id of the duty currently offered for this post or carried out at it, if any. */
    public Optional<UUID> offered(PostKey key) {
        return Optional.ofNullable(duties.get(key)).map(Duty::id);
    }

    /** The post is no longer wanted: an occupant leaves it once that breaks nothing off. */
    void dismiss(PostKey key) {
        Duty duty = duties.get(key);
        if (duty != null && duty.occupant != null) {
            duty.withdrawn = true;
        } else {
            withdraw(key);
        }
    }

    /** The post is gone, and whoever held it is let go at once. */
    public void withdraw(PostKey key) {
        Duty duty = duties.remove(key);
        if (duty != null) {
            duty.close();
            colony.withdraw(duty.spec.owner(), duty.id());
        }
    }

    void close() {
        duties.values().forEach(Duty::close);
        duties.clear();
        requests.clear();
        engaged.clear();
    }

    private final class Duty implements Tenure, Workload.Continuous {

        private volatile Post post;
        private ServerLevel level;
        private final BooleanSupplier demanded;
        private final NodeSpec spec;
        private final List<Lease> retained = new ArrayList<>();
        private Object key;
        private Worker occupant;
        private boolean closed;
        private boolean staffed;
        private boolean withdrawn;
        private boolean leaving;
        private int boardingTicks;

        Duty(Post post, BooleanSupplier demanded) {
            this.post = post;
            this.demanded = demanded;
            var builder = NodeSpec.of(UUID.randomUUID(), post.key().source(), post.site(), post.station().approach(post), this)
                .effort(WorkEffort.NONE).facility(post.key().owner()).vocation(post.requirement());
            post.station().describe(builder);
            if (post.key().source().equals(DefinedFacilities.ID)) {
                builder.doing(Doings.OPERATING, Optional.of(post.key().name()));
            }
            spec = builder.done();
        }

        @Override
        public NodeSpec spec() {
            return spec;
        }

        @Override
        public Optional<UUID> worker() {
            return post.station().worker();
        }

        @Override
        public Readiness readiness(ServerLevel world) {
            return Readiness.of(!closed && (level == null || level == world) && demanded.getAsBoolean()
                && (occupant != null || post.station().available(world, post)));
        }

        @Override
        public boolean admits(ServerLevel world, Mob body) {
            var held = leases.get(post.station().leaseKey(post));
            return (held == null || held == this) && post.station().admits(body);
        }

        @Override
        public boolean manned() {
            return occupant != null;
        }

        @Override
        public boolean stands() {
            return !closed && demanded.getAsBoolean();
        }

        @Override
        public boolean withdrawn() {
            return withdrawn;
        }

        @Override
        public boolean mayLeave(ServerLevel world) {
            return occupant == null || !engaged.containsKey(post.key())
                && post.station().atStoppingPoint(world, post, occupant.body());
        }

        @Override
        public void leaving(boolean leaving) {
            this.leaving = leaving;
        }

        @Override
        public void away() {
            if (occupant != null) {
                post.station().away(occupant.body());
            }
        }

        @Override
        public void back(ServerLevel world) {
            // A resident who got up for a need takes the place again as if new to it, though nobody else could.
            if (occupant != null && (!post.station().present(world, post, occupant.body())
                    || retained.stream().anyMatch(lease -> !lease.open()))) {
                boardingTicks = 0;
                retained.forEach(Lease::close);
                retained.clear();
                occupant = null;
            }
        }

        @Override
        public boolean directTravel() {
            return post.station().directTravel();
        }

        @Override
        public boolean mountedWork() {
            return true;
        }

        @Override
        public boolean staysAtWorkSite() {
            return true;
        }

        @Override
        public boolean arrived(ServerLevel world, Body body, Stances footing, boolean atStance) {
            if (occupant == null) {
                return atStance;
            }
            return (atStance || body.mob().isPassenger()) && post.station().present(world, post, body.mob());
        }

        @Override
        public boolean holds(ServerLevel world, Worker worker) {
            if (!readiness(world).isReady() || !admits(world, worker.body())) {
                return false;
            }
            if (occupant != null) {
                if (!post.station().present(world, post, worker.body())
                        || retained.stream().anyMatch(lease -> !lease.open())) {
                    return false;
                }
                work(world, worker);
                return true;
            }
            if (++boardingTicks <= post.station().boardingTicks(worker)) {
                return true;
            }
            key = post.station().leaseKey(post);
            leases.put(key, this);
            var boarded = post.station().board(world, post, worker.body());
            if (boarded != Post.Boarding.SEATED) {
                leases.remove(key, this);
                return boarded == Post.Boarding.WAITING;
            }
            occupant = worker;
            for (var ref : post.station().retainedControls()) {
                var lease = Controls.resolve(world, ref).flatMap(control -> Lease.take(control, worker));
                if (lease.isEmpty()) {
                    release();
                    return false;
                }
                retained.add(lease.get());
            }
            staffed = true;
            work(world, worker);
            return true;
        }

        private void work(ServerLevel world, Worker worker) {
            if (retained.isEmpty()) {
                post.station().additionalLease(world, worker).ifPresent(retained::add);
            }
            post.station().onDuty(world, worker, List.copyOf(retained));
        }

        @Override
        public Outcome commit(ServerLevel world, Worker worker) {
            return post.station().finish(worker, staffed, !closed && demanded.getAsBoolean());
        }

        @Override
        public void released(ServerLevel world, Worker worker, Ending ending) {
            release();
        }

        @Override
        public void ended(ServerLevel world, Ending ending) {
            // Done with somebody in place: the plan's part is over and the resident holds the post from now on.
            if (occupant != null && ending instanceof Ending.Done) {
                return;
            }
            if (ending instanceof Ending.Dropped || ending instanceof Ending.Revoked) {
                // A closed duty is never ready again. The plan would otherwise grow the dropped request anew and keep
                // a resident waiting for it.
                colony.withdraw(spec.owner(), id());
            }
            duties.remove(post.key(), this);
            close();
        }

        private void close() {
            closed = true;
            release();
        }

        private void release() {
            boardingTicks = 0;
            leaving = false;
            leases.remove(key, this);
            retained.forEach(Lease::close);
            retained.clear();
            if (occupant != null) {
                post.station().leave(occupant.body());
                if (post.station().dismountOnRelease() && post.stance() instanceof Stances.Seat seat) {
                    io.github.izakyl.folkways.core.work.api.Seating.rise(occupant.body(), seat);
                }
                occupant = null;
            }
        }
    }
}

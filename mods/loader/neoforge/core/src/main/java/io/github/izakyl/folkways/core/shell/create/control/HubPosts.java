package io.github.izakyl.folkways.core.shell.create.control;

import io.github.izakyl.folkways.core.facility.api.Controls;
import io.github.izakyl.folkways.core.facility.api.Post;
import io.github.izakyl.folkways.core.facility.api.PostDefinition;
import io.github.izakyl.folkways.core.facility.api.Posts;
import io.github.izakyl.folkways.core.facility.api.control.PostKey;
import io.github.izakyl.folkways.core.facility.api.control.ControlRef;
import io.github.izakyl.folkways.core.facility.api.linkage.Linkage;
import io.github.izakyl.folkways.core.facility.api.linkage.Tables;
import io.github.izakyl.folkways.core.facility.api.control.Reading;
import io.github.izakyl.folkways.core.facility.api.control.Signal;
import io.github.izakyl.folkways.core.facility.api.control.SignalType;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

public final class HubPosts {
    public static final String PART = "level";
    public static final String THROTTLE = "throttle";
    private static final SignalType.Real THROTTLE_TYPE = new SignalType.Real(0, 1, 0);
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("folkways_core", "control_hub");
    private static final SignalType.Real TYPE = new SignalType.Real(0, 15, 1);
    private static final Map<ServerLevel, Set<Typewriter>> LOADED = new HashMap<>();

    private HubPosts() {
    }

    static void install() {
        Controls.register(ID, Controls.SPECIFIC, Set.of(PART, THROTTLE)::contains, (level, at) -> {
            if (terminal(level, at) == null) {
                return List.of();
            }
            var channel = new Channel(at);
            return throttle(level, at).isPresent() ? List.of(channel, new Throttle(at)) : List.of(channel);
        });
        Posts.register((level, colony) -> LOADED.getOrDefault(level, Set.of()).stream()
            .filter(hub -> !hub.isRemoved() && level.isLoaded(hub.getBlockPos()))
            .flatMap(hub -> post(level, hub).stream()).map(HubPosts::withThrottle).toList());
        LinkageState.install();
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> LOADED.remove(event.getLevel()));
    }

    static Set<Typewriter> loaded(ServerLevel level) {
        return Set.copyOf(LOADED.getOrDefault(level, Set.of()));
    }

    private static Post withThrottle(Post post) {
        return new Post(post.key(), post.site(), post.stance(), ref -> post.covers().test(ref)
            || ref.part().equals(THROTTLE) && post.covers().test(new ControlRef(ref.at(), PART)),
            post.demand(), post.station());
    }

    private static Optional<double[]> throttle(ServerLevel level, WorldPos at) {
        return Optional.ofNullable(terminal(level, at)).flatMap(Terminal::hub)
            .flatMap(hub -> analysis(level, hub).throttle(at));
    }

    private record Analysed(long tick, List<BlockPos> points, Linkage.Result result) {
    }

    private static final Map<Typewriter, Analysed> ANALYSED = new java.util.WeakHashMap<>();

    /** One analysis per typewriter per tick: throttle discovery, validity and feedback all read it. */
    private static Linkage.Result analysis(ServerLevel level, Typewriter hub) {
        long now = level.getGameTime();
        List<BlockPos> points = hub.points();
        Analysed cached = ANALYSED.get(hub);
        if (cached == null || cached.tick() != now || !cached.points().equals(points)) {
            cached = new Analysed(now, points, Linkage.analyze(level, points));
            ANALYSED.put(hub, cached);
        }
        return cached.result();
    }

    private record Throttle(WorldPos anchor) implements Signal {
        @Override
        public String part() {
            return THROTTLE;
        }

        @Override
        public Object leaseKey() {
            return new ControlRef(anchor, PART);
        }

        @Override
        public SignalType type() {
            return THROTTLE_TYPE;
        }

        @Override
        public boolean valid(ServerLevel level) {
            return throttle(level, anchor).isPresent();
        }

        // Written only from the typewriter's post, which covers the throttle with the channel it drives.
        @Override
        public boolean direct() {
            return false;
        }

        @Override
        public Optional<Stances> stance(ServerLevel level) {
            return Optional.empty();
        }

        @Override
        public boolean admits(Mob writer) {
            return new Channel(anchor).admits(writer);
        }

        @Override
        public Optional<Reading> feedback() {
            return Optional.of(level -> throttle(level, anchor)
                .flatMap(table -> Optional.ofNullable(terminal(level, anchor))
                    .map(terminal -> Value.of(Tables.normalized(table, terminal.signal())))));
        }

        @Override
        public Value commandTarget(ServerLevel level, Value requested) {
            if (requested instanceof Value.Real(double number)) {
                return throttle(level, anchor).map(table -> Value.of(Tables.normalized(table,
                    Tables.nearest(table, number)))).orElse(requested);
            }
            return requested;
        }

        @Override
        public Write write(ServerLevel level, Mob writer, Value value) {
            if (!(value instanceof Value.Real(double number)) || THROTTLE_TYPE.check(value).isPresent()) {
                return Write.REFUSED;
            }
            return throttle(level, anchor)
                .map(table -> new Channel(anchor).write(level, writer, Value.of(Tables.nearest(table, number))))
                .orElse(Write.REFUSED);
        }
    }

    static void loaded(ServerLevel level, Typewriter hub) {
        LOADED.computeIfAbsent(level, world -> new HashSet<>()).add(hub);
    }

    static List<Typewriter> hubs(ServerLevel level) {
        return List.copyOf(LOADED.getOrDefault(level, Set.of()));
    }

    static void unloaded(ServerLevel level, Typewriter hub) {
        var hubs = LOADED.get(level);
        if (hubs != null) {
            hubs.remove(hub);
        }
    }

    static PostKey key(ServerLevel level, Typewriter hub) {
        return new PostKey(ID, hub.id(), level.dimension().location() + "/" + hub.getBlockPos().asLong());
    }

    static Optional<Post> post(ServerLevel level, Typewriter hub) {
        if (hub.points().isEmpty() && hub.stations().isEmpty()) {
            return Optional.empty();
        }
        return PostDefinition.atSeatBlock(level, WorldSpaces.at(level, hub.seat()), key(level, hub), ref ->
            ref.part().equals(HelmServo.PART) && ref.at().equals(WorldSpaces.at(level, hub.getBlockPos()))
                || ref.at().in(level) && hub.coversStation(ref.at().block(level))
                    && Controls.signal(level, ref.at(), ref.part()).filter(Links::linkable).isPresent()
                || ref.part().equals(PART)
                    && Optional.ofNullable(terminal(level, ref.at())).flatMap(Terminal::hub).orElse(null) == hub,
            new Post.Demand(Post.Staffing.ON_DEMAND));
    }

    private static Terminal terminal(ServerLevel level, WorldPos at) {
        if (!at.in(level) || !level.isLoaded(at.block(level))) {
            return null;
        }
        return level.getBlockEntity(at.block(level)) instanceof Terminal terminal ? terminal : null;
    }

    private record Channel(WorldPos anchor) implements Signal {
        @Override
        public String part() {
            return PART;
        }

        @Override
        public SignalType type() {
            return TYPE;
        }

        @Override
        public boolean valid(ServerLevel level) {
            return hub(level).isPresent();
        }

        // Written only by the resident seated at the typewriter's post, which names this channel.
        @Override
        public boolean direct() {
            return false;
        }

        @Override
        public Optional<Stances> stance(ServerLevel level) {
            return Optional.empty();
        }

        @Override
        public Optional<Reading> feedback() {
            return Optional.of(level -> Optional.ofNullable(terminal(level, anchor))
                .map(terminal -> Value.of(terminal.signal())));
        }

        @Override
        public Optional<Reading> commandFeedback() {
            return Optional.of(level -> Optional.ofNullable(terminal(level, anchor))
                .map(terminal -> Value.of(terminal.output())));
        }

        @Override
        public boolean admits(Mob writer) {
            return writer != null && Bodies.of(writer).isPresent();
        }

        @Override
        public Write write(ServerLevel level, Mob writer, Value value) {
            Terminal terminal = terminal(level, anchor);
            if (!(value instanceof Value.Real(double number)) || TYPE.check(value).isPresent()
                    || terminal == null || !admits(writer) || !terminal.staffedBy(writer)) {
                return Write.REFUSED;
            }
            terminal.output(writer, (int) Math.rint(number));
            return Write.WRITTEN;
        }

        private Optional<Typewriter> hub(ServerLevel level) {
            return Optional.ofNullable(terminal(level, anchor)).flatMap(Terminal::hub);
        }
    }
}

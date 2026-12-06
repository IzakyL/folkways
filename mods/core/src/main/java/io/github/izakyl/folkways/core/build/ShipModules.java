package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.HullSocket;
import io.github.izakyl.folkways.core.build.draft.HullWorld;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.ship.ShipRouter;
import io.github.izakyl.folkways.core.build.ship.ShipStyle;
import io.github.izakyl.folkways.core.build.ship.ShipStyles;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import io.github.izakyl.folkways.core.world.api.Shipyards;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Sets a module down on a ship and joins it up: after the module is drawn at its socket, each socket kind its style
 * requires is routed through the ship to a compatible socket already aboard, and the route is drawn by the style's
 * connector pattern for that kind. The connectors are filed (or raised) with the module, which waits for them.
 * A kind no route can be found for is said, and the module is still built.
 */
final class ShipModules {

    static final String UNCONNECTED = "folkways.ship.unconnected";
    static final String PLACED = "folkways.ship.placed";
    static final String UNAVAILABLE = "folkways.ship.module_unavailable";
    static final String NOT_ABOARD = "folkways.ship.not_aboard";
    /** How far past the ship's own box a connector may run. */
    static final int REACH = 8;

    /** A module drawn at its socket, the connectors drawn to join it, and the kinds left unjoined. */
    record Plan(Rounds.Once.Drafted module, List<Link> links, List<String> unmet) {
    }

    record Link(ShipRouter.Route route, ResourceLocation pattern, Rounds.Once.Drafted drawn) {
    }

    private ShipModules() {
    }

    /** Draws the module and its connectors and files them with the colony, the module after its connectors. */
    static CompletableFuture<Commissions.Said> file(ServerLevel level, BuildPresence site, Pattern pattern,
            Hint.Socket hint, Chosen settings, Direction facing, String siteName, Optional<UUID> playerId,
            String playerName, Optional<String> source, boolean autoDamageControl) {
        return plan(level, pattern, hint, settings, facing).thenApply(planned -> planned.get()
            .map(plan -> fileAll(level, site, pattern, hint, settings, facing, siteName, playerId, playerName, source,
                autoDamageControl, plan))
            .orElse(planned.refusal()));
    }

    /** Draws the module and its connectors and raises them at once, the connectors first. */
    static CompletableFuture<Commissions.Said> raise(ServerLevel level, BuildPresence site, Pattern pattern,
            Hint.Socket hint, Chosen settings, Direction facing, boolean autoDamageControl, Optional<UUID> playerId,
            Optional<String> source) {
        return plan(level, pattern, hint, settings, facing).thenCompose(planned -> {
            if (planned.get().isEmpty()) {
                return CompletableFuture.completedFuture(planned.refusal());
            }
            Plan plan = planned.get().get();
            for (Rounds.Once.Drafted drawn : drawings(plan)) {
                Shipyards.reserve(level, hint.frame(), drawn.corner(), drawn.blueprint().volume().size());
            }
            CompletableFuture<Commissioning.Result> chain = CompletableFuture.completedFuture(null);
            for (Link link : plan.links()) {
                chain = chain.thenCompose(ignored -> BuildPackets.raised(level, site, link.drawn().blueprint(),
                    link.drawn().corner(), "pattern:" + link.pattern(), BuildPackets.maintenance(new CompoundTag(),
                        autoDamageControl), Direction.NORTH, link.drawn().marks(), playerId));
            }
            CompoundTag saved = BuildPackets.maintenance(settings.save(), autoDamageControl);
            source.ifPresent(inline -> saved.putString(BuildingScripts.INLINE_SOURCE, inline));
            return chain.thenCompose(ignored -> BuildPackets.raised(level, site, plan.module().blueprint(),
                    plan.module().corner(), "pattern:" + pattern.id(), saved, facing, plan.module().marks(), playerId))
                .thenApply(result -> new Commissions.Said(result.filed(), told(result.message(), plan)));
        });
    }

    /** What drawing came to: a plan, or why there is none. */
    record Planned(Optional<Plan> get, Commissions.Said refusal) {

        static Planned refused(Component why) {
            return new Planned(Optional.empty(), new Commissions.Said(false, why));
        }
    }

    /** Draws the module, routes each required socket kind and draws its connector; on the server's thread. */
    static CompletableFuture<Planned> plan(ServerLevel level, Pattern pattern, Hint.Socket hint, Chosen settings,
            Direction facing) {
        if (ShipStyles.unavailable().contains(pattern.id())) {
            return CompletableFuture.completedFuture(Planned.refused(Component.translatable(UNAVAILABLE)));
        }
        if (WorldSpaces.frame(level, hint.frame()).filter(frame -> WorldSpaces.containing(level, hint.at())
                .map(WorldSpaces.Frame::id).filter(hint.frame()::equals).isPresent()).isEmpty()) {
            return CompletableFuture.completedFuture(Planned.refused(Component.translatable(NOT_ABOARD)));
        }
        return Rounds.drawOnce(level, pattern, hint, settings, facing).thenCompose(once -> {
            if (!(once instanceof Rounds.Once.Drafted module)) {
                return CompletableFuture.completedFuture(Planned.refused(((Rounds.Once.Refused) once).why()));
            }
            Optional<ShipStyle> style = ShipStyles.of(pattern.id());
            Routing routing = Routing.of(level, hint.frame(), module);
            List<ShipRouter.Route> routes = new ArrayList<>();
            List<String> unmet = new ArrayList<>();
            Set<String> required = new LinkedHashSet<>();
            routing.own.forEach(socket -> {
                if (style.map(found -> found.required().contains(socket.type())).orElse(true)) {
                    required.add(socket.type());
                }
            });
            for (String type : required) {
                Optional<ShipRouter.Route> best = Optional.empty();
                for (HullSocket socket : routing.own) {
                    if (!socket.type().equals(type)) {
                        continue;
                    }
                    Optional<ShipRouter.Route> found = ShipRouter.route(routing, socket, routing.aboard);
                    if (found.isPresent() && (best.isEmpty() || found.get().cells().size() < best.get().cells().size())) {
                        best = found;
                    }
                }
                if (best.isEmpty() || !best.get().meets() && style.flatMap(found -> found.connector(type)).isEmpty()) {
                    unmet.add(type);
                    continue;
                }
                routing.take(best.get());
                routes.add(best.get());
            }
            List<CompletableFuture<Optional<Link>>> drawn = new ArrayList<>();
            for (ShipRouter.Route route : routes) {
                if (route.meets()) {
                    continue;
                }
                ResourceLocation connector = style.flatMap(found -> found.connector(route.from().type())).orElseThrow();
                Optional<Pattern> found = Patterns.find(connector);
                if (found.isEmpty()) {
                    unmet.add(route.from().type());
                    continue;
                }
                drawn.add(drawLink(level, found.get(), route));
            }
            return CompletableFuture.allOf(drawn.toArray(CompletableFuture[]::new)).thenApply(done -> {
                List<Link> links = new ArrayList<>();
                for (int at = 0; at < drawn.size(); at++) {
                    Optional<Link> link = drawn.get(at).join();
                    if (link.isPresent()) {
                        links.add(link.get());
                    }
                }
                routes.stream().filter(route -> !route.meets()).map(route -> route.from().type())
                    .filter(type -> links.stream().noneMatch(link -> link.route().from().type().equals(type)))
                    .filter(type -> !unmet.contains(type)).forEach(unmet::add);
                return new Planned(Optional.of(new Plan(module, links, List.copyOf(unmet))),
                    new Commissions.Said(true, Component.empty()));
            });
        });
    }

    /**
     * The connector is drawn along the route with the sockets at its ends. Redstone is drawn from its control
     * output toward its input so that directional repeaters face the incoming signal.
     */
    private static CompletableFuture<Optional<Link>> drawLink(ServerLevel level, Pattern connector,
            ShipRouter.Route route) {
        Hint.Path path = new Hint.Path(pointsOf(route));
        if (!connector.accepts(path)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        Chosen defaults = Chosen.load(connector.knobs(), new CompoundTag());
        Direction facing = reverseRedstone(route) ? route.to().facing() : route.from().facing();
        return Rounds.drawOnce(level, connector, path, defaults, facing).thenApply(once ->
            once instanceof Rounds.Once.Drafted drawn
                ? Optional.of(new Link(route, connector.id(), drawn)) : Optional.empty());
    }

    private static Commissions.Said fileAll(ServerLevel level, BuildPresence site, Pattern pattern, Hint.Socket hint,
            Chosen settings, Direction facing, String siteName, Optional<UUID> playerId, String playerName,
            Optional<String> source, boolean autoDamageControl, Plan plan) {
        Set<UUID> after = new LinkedHashSet<>();
        for (Link link : plan.links()) {
            Rounds.Once.Drafted drawn = link.drawn();
            if (!Shipyards.reserve(level, hint.frame(), drawn.corner(), drawn.blueprint().volume().size())) {
                continue;
            }
            site.file(level, drawn.blueprint(), drawn.corner(), "", playerId, playerName, link.pattern(),
                new Hint.Path(pointsOf(link.route())), BuildPackets.maintenance(new CompoundTag(), autoDamageControl),
                Direction.NORTH, Optional.empty(), drawn.marks()).ifPresent(order -> after.add(order.id()));
        }
        Rounds.Once.Drafted module = plan.module();
        Optional<BlockPos> laid = site.lay(level, new Hull.Into(hint.frame()), module.corner(), module.blueprint());
        if (laid.isEmpty()) {
            return new Commissions.Said(false, Component.translatable(NOT_ABOARD));
        }
        Optional<BlueprintBuildOrder> filed = site.file(level, module.blueprint(), laid.get(), siteName, playerId,
            playerName, pattern.id(), hint, BuildPackets.maintenance(settings.save(), autoDamageControl), facing,
            source, module.marks());
        if (filed.isEmpty()) {
            return new Commissions.Said(false,
                Component.translatable("folkways.blueprint.too_many", BlueprintBook.MAX_BUILD_ORDERS));
        }
        site.follow(filed.get().id(), after);
        return new Commissions.Said(true, told(Component.translatable("folkways.blueprint.placed",
            filed.get().name()), plan));
    }

    private static List<Rounds.Once.Drafted> drawings(Plan plan) {
        List<Rounds.Once.Drafted> all = new ArrayList<>(plan.links().stream().map(Link::drawn).toList());
        all.add(plan.module());
        return all;
    }

    private static List<BlockPos> pointsOf(ShipRouter.Route route) {
        List<BlockPos> points = new ArrayList<>();
        points.add(route.from().cell());
        points.addAll(route.cells());
        points.add(route.to().cell());
        if (reverseRedstone(route)) Collections.reverse(points);
        return points;
    }

    private static boolean reverseRedstone(ShipRouter.Route route) {
        return route.mode() == ShipRouter.Mode.REDSTONE && route.to().type().equals(HullSocket.CONTROL);
    }

    // What was done, and which socket kinds were left unjoined.
    private static Component told(Component said, Plan plan) {
        if (plan.unmet().isEmpty()) {
            return Component.translatable(PLACED, said, plan.links().size());
        }
        return Component.translatable(UNCONNECTED, said, String.join(", ", plan.unmet()));
    }

    /**
     * The ship as routing reads it, taken on the server's thread: the stored cells it spans with room around them,
     * the new module's box (no connector runs through it) and its sockets, the sockets already aboard, and the
     * cells routes taken so far have claimed.
     */
    static final class Routing implements ShipRouter.Space {

        final List<HullSocket> own;
        final List<HullSocket> aboard;
        private final ServerLevel level;
        private final BoundingBox reach;
        private final BoundingBox module;
        private final Map<BlockPos, BlockState> laid;
        private final Set<BlockPos> taken = new HashSet<>();
        private final Set<BlockPos> wired = new HashSet<>();

        private Routing(ServerLevel level, BoundingBox reach, BoundingBox module, Map<BlockPos, BlockState> laid,
                List<HullSocket> own, List<HullSocket> aboard) {
            this.level = level;
            this.reach = reach;
            this.module = module;
            this.laid = laid;
            this.own = own;
            this.aboard = aboard;
        }

        static Routing of(ServerLevel level, UUID frame, Rounds.Once.Drafted drafted) {
            Map<BlockPos, BlockState> laid = new LinkedHashMap<>();
            for (BlueprintBlock block : drafted.blueprint().blocks()) {
                laid.put(drafted.corner().offset(block.offset()), block.state());
            }
            Set<BlockPos> solid = new HashSet<>();
            laid.forEach((at, state) -> {
                if (!state.isAir()) {
                    solid.add(at);
                }
            });
            BoundingBox module = BoundingBox.encapsulatingPositions(laid.keySet())
                .orElse(new BoundingBox(drafted.corner()));
            Map<String, List<BlockPos>> marks = new HashMap<>();
            drafted.marks().moved(drafted.corner()).cells().forEach(marks::put);
            List<HullSocket> own = HullSocket.labelled(marks, solid, at -> !solid.contains(at)
                && (laid.containsKey(at) || level.getBlockState(at).isAir()));
            BoundingBox ship = WorldSpaces.frame(level, frame).flatMap(space -> space.bounds().map(local ->
                local.moved(space.storageOrigin().getX(), space.storageOrigin().getY(),
                    space.storageOrigin().getZ()))).orElse(module);
            List<HullSocket> aboard = HullWorld.sockets(level, frame, ship).stream()
                .filter(socket -> !module.isInside(socket.cell())).toList();
            BoundingBox reach = new BoundingBox(Math.min(ship.minX(), module.minX()) - REACH,
                Math.min(ship.minY(), module.minY()) - REACH, Math.min(ship.minZ(), module.minZ()) - REACH,
                Math.max(ship.maxX(), module.maxX()) + REACH, Math.max(ship.maxY(), module.maxY()) + REACH,
                Math.max(ship.maxZ(), module.maxZ()) + REACH);
            return new Routing(level, reach, module, laid, own, aboard);
        }

        void take(ShipRouter.Route route) {
            taken.addAll(route.cells());
            if (route.mode() == ShipRouter.Mode.WALK) {
                route.cells().forEach(cell -> taken.add(cell.above()));
            }
            if (route.mode() == ShipRouter.Mode.REDSTONE) {
                wired.addAll(route.cells());
            }
        }

        private BlockState at(BlockPos cell) {
            BlockState planned = laid.get(cell);
            if (planned != null) {
                return planned;
            }
            return level.isLoaded(cell) ? level.getBlockState(cell) : Blocks.BEDROCK.defaultBlockState();
        }

        @Override
        public boolean open(BlockPos cell) {
            return reach.isInside(cell) && !module.isInside(cell) && !taken.contains(cell) && at(cell).isAir();
        }

        @Override
        public boolean solid(BlockPos cell) {
            BlockState state = at(cell);
            return !state.isAir() && state.isCollisionShapeFullBlock(level, cell);
        }

        @Override
        public boolean live(BlockPos cell) {
            if (wired.contains(cell)) {
                return true;
            }
            BlockState state = at(cell);
            return state.isSignalSource() || state.is(Blocks.REDSTONE_WIRE)
                || state.getBlock() instanceof io.github.izakyl.folkways.core.facility.api.linkage.RedstonePulseReceiver
                || state.hasProperty(BlockStateProperties.POWERED) || state.hasProperty(BlockStateProperties.LIT);
        }
    }
}

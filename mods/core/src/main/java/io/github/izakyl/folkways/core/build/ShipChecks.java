package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.draft.HullSocket;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.linkage.Linkage;
import io.github.izakyl.folkways.core.front.api.Placard;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.Shipyards;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * What a ship's modules need, read from the ship as it stands and never saved: whether each can be walked to from
 * the first module built aboard with a doorway, which of its sockets nothing joins, which terminals have no helm,
 * what the control linkage refuses, and how heavy it is and where its centre of mass lies. Nothing here stops a
 * module being placed; the ship's card only shows it. Like a district's figures, the reading is a cache, taken again
 * when the modules aboard change or a few hundred ticks pass.
 */
public final class ShipChecks {

    static final String TITLE = "folkways.ship.card.title";
    static final String MASS = "folkways.ship.card.mass";
    static final String UNREACHABLE = "folkways.ship.card.unreachable";
    static final String UNJOINED = "folkways.ship.card.unjoined";
    static final String UNBOUND = "folkways.ship.card.unbound";
    static final String REFUSED = "folkways.ship.card.refused";
    static final String READY = "folkways.ship.card.ready";
    static final long STALE_TICKS = 300;
    /** Past this many cells, a walk through the ship stops. */
    static final int MOST_WALKED = 1 << 15;

    /** One module aboard and what it lacks. */
    public record Module(UUID building, String name, boolean reachable, List<HullSocket> unjoined, List<BlockPos> unbound) {
    }

    /** The reading of one ship: its modules, the control refusals, its mass, and the stored box it spans. */
    public record Reading(UUID frame, List<Module> modules, List<Linkage.Rejection> refused,
            Optional<Shipyards.Mass> mass, BoundingBox box, long at, int revision) {

        public boolean ready() {
            return refused.isEmpty() && modules.stream().allMatch(module -> module.reachable()
                && module.unjoined().isEmpty() && module.unbound().isEmpty());
        }
    }

    private static final Map<Colony, Map<UUID, Reading>> CACHE = new WeakHashMap<>();

    private ShipChecks() {
    }

    /** The ships the colony has modules on in this level, each read afresh when stale. */
    static List<Reading> all(Colony colony, ServerLevel level) {
        Map<UUID, List<Building>> aboard = new LinkedHashMap<>();
        for (Building building : Buildings.all(colony)) {
            if (building.anchor().realm() instanceof Realm.Frame(UUID frame)
                    && (!ShipSockets.of(level, building).isEmpty() || ShipTerminals.hasMarks(building))) {
                aboard.computeIfAbsent(frame, id -> new ArrayList<>()).add(building);
            }
        }
        Map<UUID, Reading> cached;
        synchronized (CACHE) {
            cached = CACHE.computeIfAbsent(colony, ignored -> new LinkedHashMap<>());
        }
        List<Reading> found = new ArrayList<>();
        cached.keySet().retainAll(aboard.keySet());
        aboard.forEach((frame, modules) -> {
            int revision = modules.stream().map(Building::id).toList().hashCode();
            Reading last = cached.get(frame);
            if (last == null || last.revision() != revision || level.getGameTime() - last.at() > STALE_TICKS) {
                read(level, frame, modules, revision).ifPresent(reading -> cached.put(frame, reading));
            }
            Optional.ofNullable(cached.get(frame)).ifPresent(found::add);
        });
        return List.copyOf(found);
    }

    /** Reads a ship now; nothing while it is not loaded here. */
    static Optional<Reading> read(ServerLevel level, UUID frame, List<Building> modules, int revision) {
        var space = WorldSpaces.frame(level, frame);
        if (space.isEmpty() || space.get().bounds().isEmpty()) {
            return Optional.empty();
        }
        BlockPos origin = space.get().storageOrigin();
        BoundingBox box = space.get().bounds().get().moved(origin.getX(), origin.getY(), origin.getZ());
        List<Building> sorted = modules.stream().sorted(Comparator.comparingLong(Building::builtAt)).toList();
        Map<UUID, List<HullSocket>> sockets = new LinkedHashMap<>();
        sorted.forEach(building -> sockets.put(building.id(), ShipSockets.of(level, building)));
        // Walking is read from the first module built aboard, through every walk socket it has.
        Set<BlockPos> walked = new HashSet<>();
        sockets.values().stream().filter(own -> own.stream().anyMatch(socket -> socket.type().equals(HullSocket.WALK)))
            .findFirst().ifPresent(first -> first.stream().filter(socket -> socket.type().equals(HullSocket.WALK))
                .forEach(socket -> walk(level, box, socket.approach(), walked)));
        List<Module> read = new ArrayList<>();
        List<BlockPos> terminals = new ArrayList<>();
        Set<BlockPos> bound = ShipTerminals.bound(level, space.get());
        for (Building building : sorted) {
            List<HullSocket> own = sockets.get(building.id());
            List<HullSocket> walks = own.stream().filter(socket -> socket.type().equals(HullSocket.WALK)).toList();
            boolean reachable = walks.isEmpty() || walks.stream().anyMatch(socket -> walked.contains(socket.approach()));
            List<HullSocket> unjoined = new ArrayList<>();
            for (HullSocket socket : own) {
                if (!joined(level, box, socket, sockets, building.id(), walked)) {
                    unjoined.add(socket);
                }
            }
            List<BlockPos> marked = ShipTerminals.marked(building, "terminal", space.get());
            terminals.addAll(marked.stream().filter(bound::contains).toList());
            List<BlockPos> unbound = marked.stream().filter(cell -> !bound.contains(cell))
                .map(cell -> cell.subtract(origin)).toList();
            read.add(new Module(building.id(), building.name(), reachable, List.copyOf(unjoined), unbound));
        }
        List<Linkage.Rejection> refused = terminals.isEmpty() ? List.of()
            : Linkage.analyze(level, terminals).rejected();
        return Optional.of(new Reading(frame, List.copyOf(read), refused, Shipyards.mass(level, frame), box,
            level.getGameTime(), revision));
    }

    // Whether something meets the socket: for a doorway, a way walked from elsewhere aboard; for the rest, a
    // connector that runs on from it.
    private static boolean joined(ServerLevel level, BoundingBox box, HullSocket socket,
            Map<UUID, List<HullSocket>> sockets, UUID own, Set<BlockPos> walked) {
        BlockPos next = socket.approach();
        BlockState state = level.isLoaded(next) ? level.getBlockState(next) : Blocks.AIR.defaultBlockState();
        return switch (socket.type()) {
            case HullSocket.WALK -> {
                Set<BlockPos> reached = new HashSet<>();
                walk(level, box, next, reached);
                yield sockets.entrySet().stream().anyMatch(entry -> !entry.getKey().equals(own)
                    && entry.getValue().stream().anyMatch(other -> other.type().equals(HullSocket.WALK)
                        && (reached.contains(other.approach()) || other.approach().equals(socket.cell()))));
            }
            case HullSocket.SHAFT -> state.hasProperty(BlockStateProperties.AXIS)
                && BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("create");
            default -> false;
        };
    }

    /** Every cell a walker can reach from {@code from} aboard, within the ship's box and a little around it. */
    static void walk(ServerLevel level, BoundingBox box, BlockPos from, Set<BlockPos> into) {
        BoundingBox reach = box.inflatedBy(2);
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        if (standable(level, from)) {
            into.add(from);
            open.add(from);
        }
        while (!open.isEmpty() && into.size() < MOST_WALKED) {
            BlockPos at = open.poll();
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (int rise = -1; rise <= 1; rise++) {
                    BlockPos next = at.relative(side).above(rise);
                    if (reach.isInside(next) && !into.contains(next) && standable(level, next)
                            && (rise <= 0 || passable(level, at.above(2)))) {
                        into.add(next);
                        open.add(next);
                    }
                }
            }
        }
    }

    private static boolean standable(ServerLevel level, BlockPos at) {
        if (!level.isLoaded(at) || !passable(level, at) || !passable(level, at.above())) {
            return false;
        }
        BlockState under = level.getBlockState(at.below());
        return !under.getCollisionShape(level, at.below()).isEmpty();
    }

    // Open, a door, or low enough to step onto, as a carpet runner is.
    private static boolean passable(ServerLevel level, BlockPos at) {
        BlockState state = level.getBlockState(at);
        var shape = state.getCollisionShape(level, at);
        return state.getBlock() instanceof DoorBlock || shape.isEmpty()
            || shape.max(Direction.Axis.Y) <= 0.5 && level.getBlockState(at.above()).getCollisionShape(level,
                at.above()).isEmpty();
    }

    /** The ship's card: what it weighs and every lack its modules have. */
    static Placard card(ServerLevel level, Reading reading) {
        List<Line> lines = new ArrayList<>();
        lines.add(Line.said(new Notice(TITLE, List.of(Notice.count(reading.modules().size())))));
        reading.mass().ifPresent(mass -> lines.add(Line.said(new Notice(MASS, List.of(
            Notice.count(Math.round(mass.kilograms())), Notice.text(String.format(Locale.ROOT, "%.1f, %.1f, %.1f",
                mass.centre().x, mass.centre().y, mass.centre().z)))))));
        for (Module module : reading.modules()) {
            if (!module.reachable()) {
                lines.add(Line.said(new Notice(UNREACHABLE, List.of(Notice.text(module.name())))));
            }
            for (BlockPos terminal : module.unbound()) {
                lines.add(Line.said(new Notice(UNBOUND, List.of(Notice.text(module.name()),
                    Notice.text(terminal.toShortString())))));
            }
            for (HullSocket socket : module.unjoined()) {
                lines.add(Line.said(new Notice(UNJOINED, List.of(Notice.text(module.name()),
                    Notice.named("folkways.ship.socket." + socket.type())))));
            }
        }
        for (Linkage.Rejection rejection : reading.refused()) {
            BlockPos at = rejection.position().cell();
            lines.add(Line.said(new Notice(REFUSED, List.of(Notice.text(at.toShortString()),
                Notice.named("folkways.ship.linkage." + rejection.reason().name().toLowerCase(Locale.ROOT))))));
        }
        boolean warning = false;
        BoundingBox bounds = reading.box();
        for (BlockPos at : BlockPos.betweenClosed(bounds.minX(), bounds.minY(), bounds.minZ(),
                bounds.maxX(), bounds.maxY(), bounds.maxZ())) {
            if (level.isLoaded(at) && level.getBlockState(at).getBlock() instanceof
                    io.github.izakyl.folkways.core.build.api.ShipDiagnostics diagnostics) {
                for (String key : diagnostics.shipWarnings(level, at)) {
                    lines.add(Line.said(new Notice(key, List.of(Notice.text(at.toShortString())))));
                    warning = true;
                }
            }
        }
        if (reading.ready() && !warning) {
            lines.add(Line.said(new Notice(READY, List.of())));
        }
        BoundingBox box = reading.box();
        return new Placard(reading.frame(), new Placard.Outline.Box(new BlockPos(box.minX(), box.minY(), box.minZ()),
            new BlockPos(box.maxX(), box.maxY(), box.maxZ())), lines);
    }
}

package io.github.izakyl.folkways.core.build.ship;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The editor's changes to an assembly. Rooms joined to a resized room ride along with their ports; routed nets
 * stay as they are unless an end moves on its own, when their cells are dropped for routing again.
 */
public final class ShipEdits {

    private ShipEdits() {
    }

    /** What an edit leads to: the new assembly, or why not and where. */
    public sealed interface Outcome {
    }

    public record Done(ShipAssembly assembly) implements Outcome {
    }

    /** {@code reason} is a short key: {@code overlap}, {@code port_gone}, {@code port_turned} or {@code loop}. */
    public record Refused(String reason, List<BoundingBox> where) implements Outcome {
    }

    public static ShipAssembly add(ShipAssembly assembly, ShipAssemblies.Snap snap) {
        List<ShipAssembly.Room> rooms = new ArrayList<>(assembly.rooms());
        rooms.add(snap.room());
        List<ShipAssembly.Join> joins = new ArrayList<>(assembly.joins());
        joins.add(snap.join());
        return new ShipAssembly(rooms, joins, assembly.nets());
    }

    /**
     * Adds a snapped room and joins any other of its ports that meet a free port face to face, as an engine's
     * mount meets the power room it drives from.
     */
    public static ShipAssembly add(ShipAssemblies assemblies, ShipAssembly assembly, ShipAssemblies.Snap snap) {
        ShipAssembly added = add(assembly, snap);
        UUID id = snap.room().id();
        Set<ShipAssembly.End> taken = new HashSet<>();
        added.joins().forEach(join -> {
            taken.add(join.first());
            taken.add(join.second());
        });
        Map<String, RoomPort> mine = assemblies.geometry(snap.room()).ports();
        List<ShipAssembly.Join> joins = new ArrayList<>(added.joins());
        for (ShipAssembly.Room other : assembly.rooms()) {
            Map<String, RoomPort> theirs = assemblies.geometry(other).ports();
            mine.forEach((name, port) -> theirs.forEach((otherName, otherPort) -> {
                var a = new ShipAssembly.End(id, name);
                var b = new ShipAssembly.End(other.id(), otherName);
                if (!taken.contains(a) && !taken.contains(b) && port.meets(otherPort)) {
                    joins.add(new ShipAssembly.Join(b, a));
                    taken.add(a);
                    taken.add(b);
                }
            }));
        }
        return assemblies.route(new ShipAssembly(added.rooms(), joins, added.nets()));
    }

    /** Takes out a room with its joins; a net that loses an end is kept unrouted while two ends remain. */
    public static ShipAssembly remove(ShipAssembly assembly, UUID room) {
        List<ShipAssembly.Net> nets = new ArrayList<>();
        for (ShipAssembly.Net net : assembly.nets()) {
            List<ShipAssembly.End> ends = net.ends().stream().filter(end -> !end.room().equals(room)).toList();
            if (ends.size() == net.ends().size()) {
                nets.add(net);
            } else if (ends.size() >= 2) {
                nets.add(new ShipAssembly.Net(net.id(), net.type(), ends, List.of()));
            }
        }
        return new ShipAssembly(assembly.rooms().stream().filter(each -> !each.id().equals(room)).toList(),
            assembly.joins().stream().filter(join -> !join.first().room().equals(room)
                && !join.second().room().equals(room)).toList(), nets);
    }

    /**
     * Gives a room new knobs. Each joined port that moves carries the rooms beyond it by as much; a port that
     * goes, turns or would pull one room two ways refuses, as does a moved room meeting another.
     */
    public static Outcome retune(ShipAssemblies assemblies, ShipAssembly assembly, UUID id, CompoundTag knobs) {
        ShipAssembly.Room old = room(assembly, id);
        var changed = new ShipAssembly.Room(id, old.pattern(), knobs, old.origin(), old.rotation());
        ShipAssemblies.Geometry before = assemblies.geometry(old);
        ShipAssemblies.Geometry after = assemblies.geometry(changed);
        Map<UUID, BlockPos> shifts = new LinkedHashMap<>();
        for (ShipAssembly.Join join : assembly.joins()) {
            ShipAssembly.End mine;
            ShipAssembly.End theirs;
            if (join.first().room().equals(id)) {
                mine = join.first();
                theirs = join.second();
            } else if (join.second().room().equals(id)) {
                mine = join.second();
                theirs = join.first();
            } else {
                continue;
            }
            RoomPort was = before.ports().get(mine.port());
            RoomPort now = after.ports().get(mine.port());
            if (now == null) {
                return new Refused("port_gone", List.of(bounds(assemblies, assembly, theirs.room())));
            }
            if (now.face() != was.face()) {
                return new Refused("port_turned", List.of(bounds(assemblies, assembly, theirs.room())));
            }
            BlockPos shift = now.at().subtract(was.at());
            for (UUID carried : beyond(assembly, id, theirs.room())) {
                BlockPos held = shifts.putIfAbsent(carried, shift);
                if (held != null && !held.equals(shift)) {
                    return new Refused("loop", List.of(bounds(assemblies, assembly, carried)));
                }
            }
        }
        List<ShipAssembly.Room> rooms = assembly.rooms().stream().map(room -> {
            if (room.id().equals(id)) {
                return changed;
            }
            BlockPos shift = shifts.get(room.id());
            return shift == null || shift.equals(BlockPos.ZERO) ? room : new ShipAssembly.Room(room.id(),
                room.pattern(), room.knobs(), room.origin().offset(shift), room.rotation());
        }).toList();
        var moved = new ShipAssembly(rooms, assembly.joins(), assembly.nets());
        var check = assemblies.check(moved, null, mod -> true);
        Set<UUID> touched = new HashSet<>(shifts.keySet());
        touched.add(id);
        List<ShipAssemblies.Clash> known = assemblies.check(assembly, null, mod -> true).clashes();
        List<BoundingBox> fresh = check.clashes().stream()
            .filter(clash -> touched.contains(clash.first()) || touched.contains(clash.second()))
            .filter(clash -> known.stream().noneMatch(seen -> same(seen, clash)))
            .map(ShipAssemblies.Clash::where).toList();
        if (!fresh.isEmpty()) {
            return new Refused("overlap", fresh);
        }
        return new Done(assemblies.route(new ShipAssembly(rooms, assembly.joins(),
            settle(assembly.nets(), ports(assemblies, assembly), ports(assemblies, moved)))));
    }

    private static boolean same(ShipAssemblies.Clash a, ShipAssemblies.Clash b) {
        return Set.of(a.first(), a.second()).equals(Set.of(b.first(), b.second()));
    }

    /**
     * Which nets stay locked: one whose ends all stay put is kept as it is, one whose ends all move together is
     * carried along, and any other loses its cells to be routed again.
     */
    public static List<ShipAssembly.Net> settle(List<ShipAssembly.Net> nets,
            Function<ShipAssembly.End, RoomPort> before, Function<ShipAssembly.End, RoomPort> after) {
        List<ShipAssembly.Net> settled = new ArrayList<>();
        for (ShipAssembly.Net net : nets) {
            BlockPos common = null;
            boolean together = true;
            for (ShipAssembly.End end : net.ends()) {
                RoomPort was = before.apply(end);
                RoomPort now = after.apply(end);
                if (was == null || now == null || was.face() != now.face() || was.spin() != now.spin()) {
                    together = false;
                    break;
                }
                BlockPos shift = now.at().subtract(was.at());
                if (common != null && !common.equals(shift)) {
                    together = false;
                    break;
                }
                common = shift;
            }
            if (!together) {
                settled.add(new ShipAssembly.Net(net.id(), net.type(), net.ends(), List.of()));
            } else if (common == null || common.equals(BlockPos.ZERO)) {
                settled.add(net);
            } else {
                BlockPos shift = common;
                settled.add(new ShipAssembly.Net(net.id(), net.type(), net.ends(), net.cells().stream()
                    .map(cell -> new ShipAssembly.RouteCell(cell.at().offset(shift), cell.state())).toList()));
            }
        }
        return settled;
    }

    /** Preserve routes from the built baseline even if the replacement was submitted without route cells. */
    public static ShipAssembly carry(ShipAssemblies assemblies, ShipAssembly before, ShipAssembly replacement) {
        List<ShipAssembly.Net> carried = new ArrayList<>(settle(before.nets(), ports(assemblies, before),
            ports(assemblies, replacement)));
        for (ShipAssembly.Net net : replacement.nets()) {
            if (carried.stream().noneMatch(old -> old.type().equals(net.type())
                    && Set.copyOf(old.ends()).equals(Set.copyOf(net.ends())))) {
                carried.add(net);
            }
        }
        return new ShipAssembly(replacement.rooms(), replacement.joins(), carried);
    }

    /** Nets that have lost their cells and wait for the router. */
    public static List<ShipAssembly.Net> unrouted(ShipAssembly assembly) {
        return assembly.nets().stream().filter(net -> net.cells().isEmpty()).toList();
    }

    /**
     * The other ways a room hanging from one join can sit there: each of its ports of the right type, each turn
     * that fits. Empty when the room holds more than one join.
     */
    public static List<ShipAssemblies.Snap> turns(ShipAssemblies assemblies, ShipAssembly assembly, UUID id) {
        List<ShipAssembly.Join> held = assembly.joins().stream().filter(join -> join.first().room().equals(id)
            || join.second().room().equals(id)).toList();
        if (held.size() != 1) {
            return List.of();
        }
        ShipAssembly.Join join = held.getFirst();
        ShipAssembly.End anchor = join.first().room().equals(id) ? join.second() : join.first();
        ShipAssembly.Room room = room(assembly, id);
        ShipAssembly rest = remove(assembly, id);
        List<ShipAssemblies.Snap> ways = new ArrayList<>();
        for (String port : assemblies.geometry(room).ports().keySet()) {
            assemblies.snap(rest, anchor, room, port).stream().filter(ShipAssemblies.Snap::fits).forEach(ways::add);
        }
        return ways;
    }

    /** Swaps a room for another way of sitting on the same join, keeping its place in the room order. */
    public static ShipAssembly place(ShipAssembly assembly, ShipAssemblies.Snap way) {
        UUID id = way.room().id();
        List<ShipAssembly.Room> rooms = assembly.rooms().stream()
            .map(room -> room.id().equals(id) ? way.room() : room).toList();
        List<ShipAssembly.Join> joins = assembly.joins().stream().map(join ->
            join.first().room().equals(id) || join.second().room().equals(id) ? way.join() : join).toList();
        return new ShipAssembly(rooms, joins, assembly.nets());
    }

    public static ShipAssembly remove(ShipAssemblies assemblies, ShipAssembly assembly, UUID room) {
        return assemblies.route(remove(assembly, room));
    }

    public static ShipAssembly place(ShipAssemblies assemblies, ShipAssembly assembly, ShipAssemblies.Snap way) {
        ShipAssembly moved = place(assembly, way);
        return assemblies.route(new ShipAssembly(moved.rooms(), moved.joins(),
            settle(assembly.nets(), ports(assemblies, assembly), ports(assemblies, moved))));
    }

    // The rooms reached from start without passing through the room being changed.
    private static List<UUID> beyond(ShipAssembly assembly, UUID changed, UUID start) {
        Map<UUID, List<UUID>> links = new HashMap<>();
        for (ShipAssembly.Join join : assembly.joins()) {
            links.computeIfAbsent(join.first().room(), ignored -> new ArrayList<>()).add(join.second().room());
            links.computeIfAbsent(join.second().room(), ignored -> new ArrayList<>()).add(join.first().room());
        }
        List<UUID> reached = new ArrayList<>();
        Set<UUID> seen = new HashSet<>(Set.of(changed));
        var queue = new ArrayDeque<UUID>(List.of(start));
        while (!queue.isEmpty()) {
            UUID next = queue.poll();
            if (seen.add(next)) {
                reached.add(next);
                queue.addAll(links.getOrDefault(next, List.of()));
            }
        }
        return reached;
    }

    private static Function<ShipAssembly.End, RoomPort> ports(ShipAssemblies assemblies, ShipAssembly assembly) {
        Map<UUID, ShipAssemblies.Geometry> drawn = new HashMap<>();
        return end -> {
            Optional<ShipAssembly.Room> room = assembly.rooms().stream()
                .filter(each -> each.id().equals(end.room())).findFirst();
            if (room.isEmpty()) {
                return null;
            }
            return drawn.computeIfAbsent(end.room(), ignored -> assemblies.geometry(room.get()))
                .ports().get(end.port());
        };
    }

    private static BoundingBox bounds(ShipAssemblies assemblies, ShipAssembly assembly, UUID id) {
        return assemblies.geometry(room(assembly, id)).bounds();
    }

    private static ShipAssembly.Room room(ShipAssembly assembly, UUID id) {
        return assembly.rooms().stream().filter(room -> Objects.equals(room.id(), id)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("No room " + id));
    }
}

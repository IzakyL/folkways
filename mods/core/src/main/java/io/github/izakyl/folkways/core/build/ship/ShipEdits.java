package io.github.izakyl.folkways.core.build.ship;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;

/** Joins snapped rooms and preserves routed nets when a built assembly changes. */
public final class ShipEdits {

    private ShipEdits() {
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
}

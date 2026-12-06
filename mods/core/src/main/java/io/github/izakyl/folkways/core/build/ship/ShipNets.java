package io.github.izakyl.folkways.core.build.ship;

import io.github.izakyl.folkways.core.build.draft.Draft;
import io.github.izakyl.folkways.core.shell.ae2.Ae2ShipCable;
import io.github.izakyl.folkways.core.world.api.StructurePayload;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Forms one net per medium and translates between route geometry and block states. */
final class ShipNets {
    private static final Map<String, String> MODS = Map.of("shaft", "create", "ae2", "ae2", "rs2", "refinedstorage");
    private static final Comparator<ShipAssembly.End> ORDER = Comparator.comparing(ShipAssembly.End::room)
        .thenComparing(ShipAssembly.End::port);

    record Routed(ShipAssembly assembly, List<NegotiatedRouter.Failure> failures) {
    }

    private ShipNets() {
    }

    static Routed route(ShipAssembly assembly, Map<UUID, ShipAssemblies.Geometry> rooms,
            Map<BlockPos, Draft.Cell> cells, Predicate<String> loaded) {
        Map<ShipAssembly.End, RoomPort> ports = new HashMap<>();
        rooms.forEach((id, room) -> room.ports().forEach((name, port) -> ports.put(new ShipAssembly.End(id, name), port)));
        Set<ShipAssembly.End> joined = new HashSet<>();
        for (var join : assembly.joins()) {
            joined.add(join.first());
            joined.add(join.second());
        }
        List<ShipAssembly.Net> formed = new ArrayList<>(assembly.nets().stream()
            .filter(net -> net.type().equals("walk")).toList());
        List<NegotiatedRouter.Net> requests = new ArrayList<>();
        List<NegotiatedRouter.Failure> failures = new ArrayList<>();
        for (String type : List.of("ae2", "chain", "rs2", "shaft")) {
            List<ShipAssembly.End> ends = ports.keySet().stream().filter(end -> !joined.contains(end)
                && ports.get(end).type().equals(type)).sorted(ORDER).toList();
            if (ends.size() < 2 || ends.stream().noneMatch(end -> ports.get(end).needs())
                    || ends.stream().noneMatch(end -> ports.get(end).offers())) {
                continue;
            }
            UUID id = UUID.nameUUIDFromBytes((type + ends).getBytes(StandardCharsets.UTF_8));
            var prior = assembly.nets().stream().filter(net -> net.type().equals(type)
                && Set.copyOf(net.ends()).equals(Set.copyOf(ends))).findFirst();
            var net = new ShipAssembly.Net(id, type, ends, List.of());
            formed.add(net);
            if (type.equals("chain")) {
                failures.add(new NegotiatedRouter.Failure(id, "unsupported", Set.of()));
                continue;
            }
            if (!loaded.test(MODS.get(type)) || block(type, 1) == null) {
                failures.add(new NegotiatedRouter.Failure(id, "missing_mod", Set.of()));
                continue;
            }
            Map<BlockPos, Integer> locked = new LinkedHashMap<>();
            prior.ifPresent(old -> old.cells().forEach(cell -> {
                int shape = axes(type, cell.state());
                if (shape != 0) {
                    locked.put(cell.at(), shape);
                }
            }));
            requests.add(new NegotiatedRouter.Net(id, type, ends.getFirst().toString(), ends.stream().map(ports::get)
                .map(port -> new NegotiatedRouter.Terminal(port.at(), port.face())).toList(), locked));
        }
        if (!requests.isEmpty()) {
            Set<BlockPos> occupied = new HashSet<>();
            rooms.values().forEach(room -> room.cells().forEach((at, cell) -> {
                if (!cell.state().isAir()) {
                    occupied.add(at);
                }
            }));
            Set<BlockPos> passage = new HashSet<>();
            ports.values().stream().filter(port -> port.type().equals("walk")).forEach(port -> {
                passage.addAll(List.of(port.at(), port.at().above(), port.at().relative(port.face()),
                    port.at().relative(port.face()).above()));
            });
            BoundingBox bounds = BoundingBox.encapsulatingBoxes(rooms.values().stream()
                .map(ShipAssemblies.Geometry::bounds).toList()).orElseThrow();
            BoundingBox box = new BoundingBox(bounds.minX() - 1, bounds.minY() - 1, bounds.minZ() - 1,
                bounds.maxX() + 1, bounds.maxY() + 1, bounds.maxZ() + 1);
            NegotiatedRouter.Result routed = NegotiatedRouter.route(new NegotiatedRouter.Space() {
                @Override
                public boolean open(BlockPos at) {
                    return box.isInside(at) && !occupied.contains(at) && !passage.contains(at);
                }

                @Override
                public double base(BlockPos at) {
                    boolean wall = java.util.Arrays.stream(Direction.values()).anyMatch(way ->
                        occupied.contains(at.relative(way)));
                    return (wall ? 0.75 : 1) + (bounds.isInside(at) ? 0 : 2);
                }

                @Override
                public boolean allowed(NegotiatedRouter.Net net, BlockPos at, int axes) {
                    if (!net.type().equals("shaft")) {
                        return true;
                    }
                    for (Direction way : Direction.values()) {
                        if ((axes & NegotiatedRouter.axis(way.getAxis())) == 0) {
                            continue;
                        }
                        BlockPos adjacent = at.relative(way);
                        Draft.Cell neighbor = cells.get(adjacent);
                        if (neighbor != null && neighbor.state().getBlock() instanceof
                                com.simibubi.create.content.kinetics.base.IRotate
                                && net.terminals().stream().noneMatch(terminal -> terminal.cell().equals(adjacent)
                                    && terminal.approach().equals(at))) {
                            return false;
                        }
                    }
                    return true;
                }
            }, requests);
            failures.addAll(routed.failures());
            formed = formed.stream().map(net -> {
                var path = routed.routes().get(net.id());
                if (path == null) {
                    return net;
                }
                return new ShipAssembly.Net(net.id(), net.type(), net.ends(), path.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey()).map(entry -> new ShipAssembly.RouteCell(entry.getKey(),
                        block(net.type(), entry.getValue()))).toList());
            }).toList();
        }
        return new Routed(new ShipAssembly(assembly.rooms(), assembly.joins(), formed), List.copyOf(failures));
    }

    private static int axes(String type, BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (!type.equals("shaft")) {
            return id.equals(type.equals("ae2") ? "ae2:cable_bus" : "refinedstorage:cable") ? 7 : 0;
        }
        if (!(id.equals("create:shaft") || id.equals("create:gearbox")) || !state.hasProperty(BlockStateProperties.AXIS)) {
            return 0;
        }
        int axis = NegotiatedRouter.axis(state.getValue(BlockStateProperties.AXIS));
        return id.equals("create:gearbox") ? 7 ^ axis : axis;
    }

    private static BlockState block(String type, int axes) {
        boolean gearbox = Integer.bitCount(axes) == 2;
        String id = switch (type) {
            case "ae2" -> "ae2:cable_bus";
            case "rs2" -> "refinedstorage:cable";
            default -> gearbox ? "create:gearbox" : "create:shaft";
        };
        Block block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElse(null);
        if (block == null) {
            return null;
        }
        BlockState state = block.defaultBlockState();
        if (type.equals("shaft")) {
            int selected = gearbox ? 7 ^ axes : axes;
            for (Direction.Axis axis : Direction.Axis.values()) {
                if (NegotiatedRouter.axis(axis) == selected) {
                    return state.setValue(BlockStateProperties.AXIS, axis);
                }
            }
        }
        return state;
    }

    static Draft.Cell cell(ShipAssembly.Net net, ShipAssembly.RouteCell cell) {
        if (!net.type().equals("ae2")) {
            return new Draft.Cell(cell.at(), cell.state());
        }
        return new Draft.Cell(cell.at(), cell.state(), Draft.Source.NONE, new StructurePayload(Ae2ShipCable.data()));
    }
}

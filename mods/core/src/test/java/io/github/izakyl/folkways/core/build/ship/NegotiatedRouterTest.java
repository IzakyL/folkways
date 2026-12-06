package io.github.izakyl.folkways.core.build.ship;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.Test;

public class NegotiatedRouterTest {

    private static BlockPos at(int x, int z) {
        return new BlockPos(x, 0, z);
    }

    private static NegotiatedRouter.Terminal terminal(int x, int z, Direction face) {
        return new NegotiatedRouter.Terminal(at(x, z).relative(face.getOpposite()), face);
    }

    private static NegotiatedRouter.Net net(int id, String type, NegotiatedRouter.Terminal... ends) {
        return new NegotiatedRouter.Net(new UUID(0, id), type, List.of(ends), Map.of());
    }

    private static NegotiatedRouter.Space space(Set<BlockPos> cells) {
        return new NegotiatedRouter.Space() {
            @Override
            public boolean open(BlockPos cell) {
                return cells.contains(cell);
            }

            @Override
            public double base(BlockPos cell) {
                return 1;
            }

            @Override
            public boolean allowed(NegotiatedRouter.Net net, BlockPos cell, int axes) {
                return true;
            }
        };
    }

    @Test
    public void negotiatesAndIsDeterministic() {
        var a = net(1, "ae2", terminal(-2, 0, Direction.EAST), terminal(2, 0, Direction.WEST));
        var b = net(2, "rs2", terminal(0, -1, Direction.SOUTH), terminal(0, 1, Direction.NORTH));
        Set<BlockPos> open = new HashSet<>();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                open.add(at(x, z));
            }
        }
        var result = NegotiatedRouter.route(space(open), List.of(a, b));
        assertTrue(result.failures().toString(), result.failures().isEmpty());
        assertEquals(result, NegotiatedRouter.route(space(open), List.of(b, a)));
        assertTrue(java.util.Collections.disjoint(result.routes().get(a.id()).keySet(), result.routes().get(b.id()).keySet()));
    }

    @Test
    public void impossibleGapReportsBothNets() {
        var a = net(1, "ae2", terminal(-1, 0, Direction.EAST), terminal(1, 0, Direction.WEST));
        var b = net(2, "rs2", terminal(0, -1, Direction.SOUTH), terminal(0, 1, Direction.NORTH));
        var result = NegotiatedRouter.route(space(Set.of(at(-1, 0), at(0, 0), at(1, 0), at(0, -1), at(0, 1))),
            List.of(a, b));
        assertEquals(2, result.failures().size());
        assertTrue(result.failures().stream().allMatch(failure -> failure.cells().contains(at(0, 0))));
    }

    @Test
    public void shaftTreeUsesGearboxesOnlyAtTurnsAndBranches() {
        var a = net(1, "shaft", terminal(-1, 0, Direction.EAST), terminal(1, 0, Direction.WEST),
            terminal(0, 1, Direction.NORTH));
        var result = NegotiatedRouter.route(space(Set.of(at(-1, 0), at(0, 0), at(1, 0), at(0, 1))), List.of(a));
        assertTrue(result.failures().isEmpty());
        var tree = result.routes().get(a.id());
        assertEquals(4, tree.size());
        assertEquals(NegotiatedRouter.axis(Direction.Axis.X), (int) tree.get(at(-1, 0)));
        assertEquals(NegotiatedRouter.axis(Direction.Axis.Z), (int) tree.get(at(0, 1)));
        assertEquals(2, Integer.bitCount(tree.get(at(0, 0))));
        var locked = new NegotiatedRouter.Net(a.id(), a.type(), a.terminals(), tree);
        Set<BlockPos> expanded = new HashSet<>(tree.keySet());
        expanded.add(at(2, 2));
        assertEquals(tree, NegotiatedRouter.route(space(expanded), List.of(locked)).routes().get(a.id()));
    }

    @Test
    public void gearboxTransfersSpinAndReversesStraightThrough() {
        int x = NegotiatedRouter.axis(Direction.Axis.X);
        int z = NegotiatedRouter.axis(Direction.Axis.Z);
        assertEquals(1, NegotiatedRouter.spinThrough(1, Direction.WEST, Direction.EAST, x));
        assertEquals(-1, NegotiatedRouter.spinThrough(1, Direction.WEST, Direction.EAST, x | z));
        assertEquals(-1, NegotiatedRouter.spinThrough(1, Direction.WEST, Direction.NORTH, x | z));
        assertEquals(1, NegotiatedRouter.spinThrough(1, Direction.WEST, Direction.SOUTH, x | z));
        var source = new NegotiatedRouter.Terminal(at(-3, 0), Direction.EAST, RoomPort.Spin.CLOCKWISE);
        var sink = new NegotiatedRouter.Terminal(at(3, 0), Direction.WEST, RoomPort.Spin.CLOCKWISE);
        var a = net(1, "shaft", source, sink);
        var result = NegotiatedRouter.route(space(Set.of(at(-2, 0), at(-1, 0), at(0, 0), at(1, 0), at(2, 0))), List.of(a));
        assertTrue(result.failures().toString(), result.failures().isEmpty());
        assertEquals(1, result.routes().get(a.id()).values().stream().filter(shape -> Integer.bitCount(shape) == 2).count());
    }

    @Test
    public void reversesOnlyTheBranchThatNeedsIt() {
        var source = new NegotiatedRouter.Terminal(at(-3, 0), Direction.EAST, RoomPort.Spin.CLOCKWISE);
        var sibling = new NegotiatedRouter.Terminal(at(0, -4), Direction.SOUTH, RoomPort.Spin.COUNTER_CLOCKWISE);
        var branch = new NegotiatedRouter.Terminal(at(4, 0), Direction.WEST, RoomPort.Spin.COUNTER_CLOCKWISE);
        var a = net(1, "shaft", source, sibling, branch);
        var open = Set.of(at(-2, 0), at(-1, 0), at(0, 0), at(1, 0), at(2, 0), at(3, 0),
            at(0, -1), at(0, -2), at(0, -3));
        var result = NegotiatedRouter.route(space(open), List.of(a));
        assertTrue(result.failures().toString(), result.failures().isEmpty());
        var tree = result.routes().get(a.id());
        assertEquals(2, Integer.bitCount(tree.get(at(0, 0))));
        assertTrue(tree.entrySet().stream().anyMatch(e -> e.getKey().getX() > 0 && Integer.bitCount(e.getValue()) == 2));
        assertTrue(tree.entrySet().stream().noneMatch(e -> e.getKey().getZ() < 0 && Integer.bitCount(e.getValue()) == 2));
    }

    @Test
    public void unavailableMediumIsReportedByAssembly() {
        var a = new UUID(0, 1);
        var b = new UUID(0, 2);
        var id = net.minecraft.resources.ResourceLocation.parse("folkways_core:room");
        var roomA = new ShipAssembly.Room(a, id, new net.minecraft.nbt.CompoundTag(), at(0, 0),
            net.minecraft.world.level.block.Rotation.NONE);
        var roomB = new ShipAssembly.Room(b, id, new net.minecraft.nbt.CompoundTag(), at(4, 0),
            net.minecraft.world.level.block.Rotation.NONE);
        var geometryA = new ShipAssemblies.Geometry(roomA, net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(at(0, 0), at(0, 0)),
            Map.of("out", new RoomPort("out", "rs2", Direction.EAST, at(0, 0))), Map.of());
        var geometryB = new ShipAssemblies.Geometry(roomB, net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(at(4, 0), at(4, 0)),
            Map.of("in", new RoomPort("in", "rs2", Direction.WEST, at(4, 0))), Map.of());
        var result = ShipNets.route(new ShipAssembly(List.of(roomA, roomB), List.of()), Map.of(a, geometryA, b, geometryB),
            Map.of(), mod -> false);
        assertEquals("missing_mod", result.failures().getFirst().reason());
        assertTrue(result.assembly().nets().getFirst().cells().isEmpty());
    }
}

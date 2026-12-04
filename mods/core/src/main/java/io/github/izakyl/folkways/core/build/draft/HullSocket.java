package io.github.izakyl.folkways.core.build.draft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * A place on a ship where something meets the hull from outside: a doorway to walk through, a shaft end, a redstone
 * input or a control output. {@code cell} is the socket itself and {@code facing} the way out of it, so whatever
 * connects to it starts at {@link #approach()}.
 */
public record HullSocket(BlockPos cell, Direction facing, String type) {

    public static final String WALK = "walk";
    public static final String SHAFT = "shaft";
    public static final String REDSTONE = "redstone";
    public static final String CONTROL = "control";
    /** A module set down freely, against no socket. */
    public static final String FREE = "";
    public static final Set<String> TYPES = Set.of(WALK, SHAFT, REDSTONE, CONTROL);
    /** How a pattern marks its own sockets: a part labelled {@code socket:walk}, {@code socket:shaft}... */
    public static final String LABEL = "socket:";

    public HullSocket {
        cell = cell.immutable();
    }

    public static boolean valid(String type) {
        return type.equals(FREE) || TYPES.contains(type);
    }

    /** The cell in front of the socket, where a connector to it begins. */
    public BlockPos approach() {
        return cell.relative(facing);
    }

    /** Which types meet: like with like, and a control output drives a redstone input. */
    public static boolean compatible(String a, String b) {
        return a.equals(b) && !a.equals(CONTROL)
            || a.equals(CONTROL) && b.equals(REDSTONE) || a.equals(REDSTONE) && b.equals(CONTROL);
    }

    /** The type a mark label names, such as {@code label:socket:walk}; nothing for any other label. */
    public static Optional<String> ofLabel(String mark) {
        String label = mark.startsWith("label:") ? mark.substring("label:".length()) : mark;
        if (!label.startsWith(LABEL)) {
            return Optional.empty();
        }
        String type = label.substring(LABEL.length());
        return TYPES.contains(type) ? Optional.of(type) : Optional.empty();
    }

    /**
     * The sockets a drawing or a building marked with {@code socket:<type>} labels, each facing out of the cells it
     * stands among; {@code own} holds the drawing's own solid cells and {@code air} says what is open beside it.
     */
    public static List<HullSocket> labelled(Map<String, List<BlockPos>> marks, Set<BlockPos> own,
            Predicate<BlockPos> air) {
        List<HullSocket> found = new ArrayList<>();
        // A socket stands on its drawing's edge: it faces out of the drawing's box where it can.
        Optional<BoundingBox> box = BoundingBox.encapsulatingPositions(own);
        Predicate<BlockPos> open = at -> !own.contains(at) && air.test(at);
        marks.forEach((mark, cells) -> ofLabel(mark).ifPresent(type -> {
            for (BlockPos cell : cells) {
                outward(cell, type, open.and(at -> box.isEmpty() || !box.get().isInside(at)), own::contains)
                    .or(() -> outward(cell, type, open, own::contains))
                    .ifPresent(facing -> found.add(new HullSocket(cell, facing, type)));
            }
        }));
        found.sort(Comparator.comparing(HullSocket::cell));
        return List.copyOf(found);
    }

    /**
     * Which way out of a socket's cell its connector leaves: a side that is open, with room to stand for a doorway
     * and a floor under a redstone line where there is one. A shaft leaves along its own axis when it has one.
     */
    public static Optional<Direction> outward(BlockPos cell, String type, Predicate<BlockPos> open,
            Predicate<BlockPos> solid) {
        Direction best = null;
        int bestScore = -1;
        for (Direction side : type.equals(SHAFT) ? Direction.values() : Direction.Plane.HORIZONTAL.stream()
                .toArray(Direction[]::new)) {
            BlockPos next = cell.relative(side);
            if (!open.test(next)) {
                continue;
            }
            int score = 1;
            if (type.equals(WALK)) {
                if (!open.test(next.above())) {
                    continue;
                }
                // Out of a room rather than into it: the way that keeps open further.
                score += open.test(next.relative(side)) ? 2 : 0;
                score += solid.test(cell.relative(side.getOpposite())) ? 0 : 1;
            } else if (!type.equals(SHAFT)) {
                score += solid.test(next.below()) ? 2 : 0;
            }
            if (score > bestScore) {
                best = side;
                bestScore = score;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * The sockets the blocks of a hull show by themselves within {@code box}: doors and two-high doorways in a
     * wall to walk through, the open ends of shafts, redstone link transmitters as inputs and receivers and control
     * terminals as outputs.
     */
    public static List<HullSocket> scan(Function<BlockPos, BlockState> blocks, BoundingBox box) {
        List<HullSocket> found = new ArrayList<>();
        Predicate<BlockPos> inside = box::isInside;
        Predicate<BlockPos> air = at -> !inside.test(at) || blocks.apply(at).isAir();
        Predicate<BlockPos> solid = at -> inside.test(at) && !blocks.apply(at).isAir()
            && !(blocks.apply(at).getBlock() instanceof DoorBlock);
        for (BlockPos at : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(),
                box.maxZ())) {
            BlockState state = blocks.apply(at);
            String type = typeOf(state, at, blocks, solid, air);
            if (type == null) {
                continue;
            }
            BlockPos cell = at.immutable();
            if (type.equals(SHAFT)) {
                Direction.Axis axis = state.getValue(BlockStateProperties.AXIS);
                Direction.stream().filter(side -> side.getAxis() == axis && air.test(cell.relative(side)))
                    .findFirst().ifPresent(side -> found.add(new HullSocket(cell, side, type)));
            } else if (type.equals(WALK)) {
                // A doorway joins both its sides: either can be walked up to.
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (air.test(cell.relative(side)) && air.test(cell.relative(side).above())
                            && !solid.test(cell.relative(side.getOpposite()))) {
                        found.add(new HullSocket(cell, side, type));
                    }
                }
            } else {
                outward(cell, type, air, solid).ifPresent(side -> found.add(new HullSocket(cell, side, type)));
            }
        }
        return List.copyOf(found);
    }

    private static String typeOf(BlockState state, BlockPos at, Function<BlockPos, BlockState> blocks,
            Predicate<BlockPos> solid, Predicate<BlockPos> air) {
        if (state.getBlock() instanceof DoorBlock) {
            return state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? WALK : null;
        }
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (id.equals("folkways_core:control_terminal")) {
            return CONTROL;
        }
        if (state.getBlock() instanceof io.github.izakyl.folkways.core.facility.api.linkage.RedstonePulseReceiver) {
            return REDSTONE;
        }
        if (id.equals("create:redstone_link")) {
            // A receiver sends a signal out like a terminal; a transmitter takes one in.
            return state.hasProperty(BlockStateProperties.POWERED) && state.getValues().keySet().stream()
                .anyMatch(property -> property.getName().equals("receiver")
                    && Boolean.TRUE.equals(state.getValue(property))) ? CONTROL : REDSTONE;
        }
        if (id.startsWith("create:") && id.endsWith("shaft") && state.hasProperty(BlockStateProperties.AXIS)) {
            return SHAFT;
        }
        if (state.isAir() && solid.test(at.below()) && air.test(at.above()) && solid.test(at.above(2))) {
            // A doorway: two cells open in a wall, floored and lintelled, walled on both sides along one axis.
            for (Direction side : List.of(Direction.EAST, Direction.SOUTH)) {
                if (solid.test(at.relative(side)) && solid.test(at.relative(side.getOpposite()))
                        && solid.test(at.above().relative(side)) && solid.test(at.above().relative(side.getOpposite()))
                        && air.test(at.relative(side.getClockWise())) && air.test(at.relative(side.getCounterClockWise()))) {
                    return WALK;
                }
            }
        }
        return null;
    }
}

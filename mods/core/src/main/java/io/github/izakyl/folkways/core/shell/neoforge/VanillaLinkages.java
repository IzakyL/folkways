package io.github.izakyl.folkways.core.shell.neoforge;

import io.github.izakyl.folkways.core.facility.api.linkage.Linkage;
import io.github.izakyl.folkways.core.facility.api.linkage.Linkages;
import io.github.izakyl.folkways.core.facility.api.linkage.Tables;
import io.github.izakyl.folkways.core.facility.api.linkage.WorldGrid;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ComparatorMode;

public final class VanillaLinkages {
    private VanillaLinkages() {
    }

    public static void install() {
        Linkages.register(ResourceLocation.parse("minecraft:redstone"), VanillaLinkages::describe);
    }

    private static Optional<Linkage.Element> describe(ServerLevel level, BlockPos pos, BlockPos incoming) {
        var state = level.getBlockState(pos);
        if (state.is(Blocks.REDSTONE_WIRE)) {
            return Optional.of(wire(level, pos, incoming));
        }
        if (!state.is(Blocks.REPEATER) && !state.is(Blocks.COMPARATOR)) {
            return Optional.empty();
        }
        Direction input = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        if (!pos.relative(input).equals(incoming)) {
            if (pos.relative(input.getOpposite()).equals(incoming) || state.is(Blocks.REPEATER)) {
                return Optional.of(Linkage.Element.empty());
            }
            return Optional.of(problem(pos, Linkage.Reason.UNKNOWN_SIGNAL_SOURCE));
        }
        double[] transfer;
        int delay;
        if (state.is(Blocks.REPEATER)) {
            if (state.getValue(BlockStateProperties.LOCKED) || List.of(input.getClockWise(), input.getCounterClockWise())
                    .stream().anyMatch(side -> level.isLoaded(pos.relative(side))
                        && level.getBlockState(pos.relative(side)).getBlock() instanceof DiodeBlock
                        && WorldGrid.canEmit(level.getBlockState(pos.relative(side)), side))) {
                return Optional.of(problem(pos, Linkage.Reason.UNKNOWN_SIGNAL_SOURCE));
            }
            transfer = Tables.repeater();
            delay = state.getValue(BlockStateProperties.DELAY) * 2;
        } else {
            int sidePower = 0;
            for (Direction side : List.of(input.getClockWise(), input.getCounterClockWise())) {
                BlockPos neighbor = pos.relative(side);
                if (!level.isLoaded(neighbor)) {
                    return Optional.of(problem(neighbor, Linkage.Reason.UNLOADED));
                }
                var adjacent = level.getBlockState(neighbor);
                if (adjacent.isSignalSource() && !adjacent.is(Blocks.REDSTONE_BLOCK)) {
                    return Optional.of(problem(neighbor, Linkage.Reason.UNKNOWN_SIGNAL_SOURCE));
                }
                if (adjacent.is(Blocks.REDSTONE_BLOCK)) {
                    sidePower = 15;
                }
            }
            transfer = Tables.comparator(sidePower, state.getValue(ComparatorBlock.MODE) == ComparatorMode.SUBTRACT);
            delay = 2;
        }
        return Optional.of(new Linkage.Element(List.of(new Linkage.Port(pos.relative(input.getOpposite()), transfer, delay)),
            List.of(), List.of()));
    }

    private static Linkage.Element wire(ServerLevel level, BlockPos pos, BlockPos incoming) {
        var state = level.getBlockState(pos);
        List<Linkage.Port> ports = new ArrayList<>();
        // Wire-to-wire links are walked both ways from whichever terminal reaches them;
        // only external sources must be proved by a separate incoming route.
        List<BlockPos> inputs = WorldGrid.potentialSources(level, pos).stream()
            .filter(source -> !level.getBlockState(source).is(Blocks.REDSTONE_WIRE)).toList();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos next = pos.relative(side);
            boolean connects = state.getValue(RedStoneWireBlock.PROPERTY_BY_DIRECTION.get(side)).isConnected();
            if (!level.isLoaded(next)) {
                if (connects) {
                    ports.add(new Linkage.Port(next, Tables.identity()));
                }
                continue;
            }
            var adjacent = level.getBlockState(next);
            // Observers react to changes in dust even if no wire arm points at the observing face.
            boolean observed = adjacent.getBlock() instanceof ObserverBlock
                && adjacent.getValue(BlockStateProperties.FACING) == side.getOpposite();
            if (adjacent.isRedstoneConductor(level, next) && level.isLoaded(next.above())
                    && level.getBlockState(next.above()).is(Blocks.REDSTONE_WIRE)) {
                next = next.above();
            } else if (!adjacent.isRedstoneConductor(level, next) && level.isLoaded(next.below())
                    && level.getBlockState(next.below()).is(Blocks.REDSTONE_WIRE)) {
                next = next.below();
            }
            var destination = level.getBlockState(next);
            if (destination.is(Blocks.REDSTONE_WIRE)) {
                if (!next.equals(incoming)) {
                    ports.add(new Linkage.Port(next, Tables.wire()));
                }
                continue;
            }
            if (next.equals(incoming) || destination.isAir() || BuiltInRegistries.BLOCK.getKey(destination.getBlock())
                    .equals(ResourceLocation.parse("folkways_core:control_terminal"))) {
                continue;
            }
            if (destination.getBlock() instanceof DiodeBlock
                    && destination.getValue(BlockStateProperties.HORIZONTAL_FACING) == side) {
                // The output face of a diode supplies this wire, not the reverse.
                continue;
            }
            if (connects || observed) {
                ports.add(new Linkage.Port(next, Tables.identity()));
            }
        }
        // A wire may emit downwards even when its shape is a dot.
        if (!pos.below().equals(incoming) && level.isLoaded(pos.below())
                && !level.getBlockState(pos.below()).isAir()) {
            ports.add(new Linkage.Port(pos.below(), Tables.identity()));
        }
        return new Linkage.Element(ports, List.of(), List.of(), Linkage.Merge.MAX, inputs);
    }

    private static Linkage.Element problem(BlockPos pos, Linkage.Reason reason) {
        return new Linkage.Element(List.of(), List.of(), List.of(new Linkage.Problem(pos, reason)));
    }
}

package io.github.izakyl.folkways.core.facility.api.linkage;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class WorldGrid implements Linkage.Grid {
    private final ServerLevel level;
    private final WorldPos realm;
    private final List<BlockPos> terminals;

    WorldGrid(ServerLevel level, List<BlockPos> terminals) {
        this.level = level;
        this.terminals = List.copyOf(terminals);
        realm = WorldPos.of(level, terminals.getFirst());
    }

    @Override
    public Linkage.Element element(BlockPos cell, BlockPos previous) {
        BlockPos position = realm.at(cell).block(level);
        BlockPos incoming = previous == null ? null : realm.at(previous).block(level);
        if (!level.isLoaded(position)) {
            return problem(cell, Linkage.Reason.UNLOADED);
        }
        if (!WorldPos.of(level, position).sameRealm(realm)) {
            return problem(cell, Linkage.Reason.CROSSES_REALM);
        }
        Linkage.Element element;
        if (terminals.contains(position)) {
            element = incoming == null ? new Linkage.Element(neighbors(level, position, null, Tables.identity()),
                List.of(), List.of()) : Linkage.Element.empty();
        } else {
            element = Linkages.describe(level, position, incoming).orElseGet(() -> fallback(position, incoming));
        }
        return new Linkage.Element(element.outputs().stream().map(port ->
            new Linkage.Port(local(port.position()), port.transfer(), port.delayTicks())).toList(),
            element.sinks().stream().map(sink -> new Linkage.Sink(local(sink.position()), sink.effect(), sink.transfer())).toList(),
            element.problems().stream().map(problem -> new Linkage.Problem(local(problem.position()), problem.reason())).toList(),
            element.merge(), element.inputs().stream().map(this::local).toList());
    }

    @Override
    public WorldPos locate(WorldPos realm, BlockPos position) {
        return WorldPos.of(level, realm.at(position).block(level));
    }

    BlockPos local(BlockPos storage) {
        return storage.subtract(realm.block(level)).offset(realm.cell());
    }

    private static Linkage.Element problem(BlockPos cell, Linkage.Reason reason) {
        return new Linkage.Element(List.of(), List.of(), List.of(new Linkage.Problem(cell, reason)));
    }

    public static List<Linkage.Port> neighbors(ServerLevel level, BlockPos position, BlockPos incoming, double[] table) {
        List<Linkage.Port> ports = new ArrayList<>();
        for (Direction side : Direction.values()) {
            BlockPos next = position.relative(side);
            if (!next.equals(incoming) && (!level.isLoaded(next) || !level.getBlockState(next).isAir())) {
                ports.add(new Linkage.Port(next, table));
            }
        }
        return ports;
    }

    /** Signal sources that could supply this block even when their current output is zero. */
    public static List<BlockPos> potentialSources(ServerLevel level, BlockPos position) {
        List<BlockPos> result = new ArrayList<>();
        for (Direction side : Direction.values()) {
            BlockPos source = position.relative(side);
            if (level.isLoaded(source) && canEmit(level.getBlockState(source), side)) {
                result.add(source);
            }
        }
        return result;
    }

    public static boolean canEmit(BlockState state, Direction towardSource) {
        if (!state.isSignalSource()) {
            return false;
        }
        if (state.getBlock() instanceof DiodeBlock) {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING) == towardSource;
        }
        if (state.getBlock() instanceof ObserverBlock) {
            return state.getValue(BlockStateProperties.FACING) == towardSource;
        }
        if (state.getBlock() instanceof RedStoneWireBlock) {
            return towardSource == Direction.UP || towardSource.getAxis().isHorizontal()
                && state.getValue(RedStoneWireBlock.PROPERTY_BY_DIRECTION.get(towardSource.getOpposite())).isConnected();
        }
        return true;
    }

    private Linkage.Element fallback(BlockPos position, BlockPos incoming) {
        BlockState state = level.getBlockState(position);
        if (state.getBlock() instanceof RedstonePulseReceiver receiver) {
            BlockPos target = receiver.pulsePosition(state, position);
            return new Linkage.Element(List.of(), List.of(new Linkage.Sink(target, Linkage.Effect.pulse,
                Tables.of(power -> power > 0 ? 1 : 0))), List.of(), Linkage.Merge.MAX, potentialSources(level, position));
        }
        if (state.isAir()) {
            return Linkage.Element.empty();
        }
        if (state.isSignalSource()) {
            for (Direction side : Direction.values()) {
                BlockPos next = position.relative(side);
                if (!next.equals(incoming) && canEmit(state, side.getOpposite())
                        && (!level.isLoaded(next) || !level.getBlockState(next).isAir())) {
                    return problem(position, Linkage.Reason.UNKNOWN_ELEMENT);
                }
            }
            return Linkage.Element.sink(position, Linkage.Effect.redstone);
        }
        // Solid construction blocks are not themselves a redstone effect. A solid conductor
        // between the input and redstone circuitry has an unknown transfer here.
        if (state.isRedstoneConductor(level, position)) {
            for (Direction side : Direction.values()) {
                BlockPos next = position.relative(side);
                if (next.equals(incoming) || !level.isLoaded(next)) {
                    continue;
                }
                if (level.getBlockState(next).isSignalSource() && !terminals.contains(next)) {
                    return problem(position, Linkage.Reason.UNKNOWN_ELEMENT);
                }
            }
            // Lamps are solid, but have an observable redstone response.
            if (!state.hasProperty(BlockStateProperties.LIT) && !state.hasProperty(BlockStateProperties.POWERED)
                    && !state.hasBlockEntity() && !(state.getBlock() instanceof net.minecraft.world.level.block.TntBlock)
                    && !(state.getBlock() instanceof net.minecraft.world.level.block.NoteBlock)) {
                return Linkage.Element.empty();
            }
        }
        return new Linkage.Element(List.of(), List.of(new Linkage.Sink(position, Linkage.Effect.redstone,
            Tables.identity())), List.of(), Linkage.Merge.MAX, potentialSources(level, position));
    }
}

package io.github.izakyl.folkways.core.shell.create.control;

import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class Typewriter extends BlockEntity {
    private final Set<BlockPos> points = new LinkedHashSet<>();
    private final Set<BlockPos> stations = new LinkedHashSet<>();
    private static final long TERMINAL = Interests.register("typewriter_terminal",
        state -> state.getBlock() instanceof TerminalBlock);
    private BlockWatch.Handle watch;
    private final Set<BlockPos> pending = new LinkedHashSet<>();
    private UUID id = UUID.randomUUID();

    public Typewriter(BlockPos pos, BlockState state) {
        super(ControlHub.TYPEWRITER_ENTITY.get(), pos, state);
    }

    public List<BlockPos> points() {
        return List.copyOf(points);
    }

    public List<BlockPos> stations() {
        return List.copyOf(stations);
    }

    List<BlockPos> links() {
        return Stream.concat(points.stream(), stations.stream()).toList();
    }

    boolean coversStation(BlockPos pos) {
        return stations.contains(pos);
    }

    UUID id() {
        return id;
    }

    boolean connected(BlockPos pos) {
        return points.contains(pos);
    }

    BlockPos seat() {
        return worldPosition.relative(getBlockState().getValue(TypewriterBlock.FACING));
    }

    void claim(BlockPos pos) {
        if (!(level instanceof ServerLevel world) || !world.hasChunkAt(pos)
                || !WorldSpaces.containing(level, worldPosition).map(WorldSpaces.Frame::id)
                    .equals(WorldSpaces.containing(level, pos).map(WorldSpaces.Frame::id))) {
            return;
        }
        if (world.getBlockEntity(pos) instanceof Terminal terminal) {
            terminal.validateOwner();
            if (!terminal.unbound() || !points.add(pos.immutable())) {
                return;
            }
            stations.remove(pos);
            terminal.attach(this);
            watchPoints();
        } else if (!Links.station(world, pos) || !stations.add(pos.immutable())) {
            return;
        }
        HubPosts.loaded(world, this);
        sync();
    }

    void remove(BlockPos pos) {
        if (points.remove(pos)) {
            watchPoints();
            sync();
        } else if (stations.remove(pos)) {
            sync();
        }
    }

    private void watchPoints() {
        if (!(level instanceof ServerLevel world)) {
            return;
        }
        if (watch == null) {
            watch = BlockWatch.immediate(world, BlockWatch.Shape.cells(points), TERMINAL, changes -> {
                for (var change : changes) {
                    if (change.rebuild()) {
                        for (BlockPos point : points) {
                            if (change.section() == null || change.section().equals(SectionPos.of(point))) {
                                pending.add(point);
                            }
                        }
                    } else {
                        pending.add(change.cell());
                    }
                }
            });
        } else {
            watch.reshape(BlockWatch.Shape.cells(points));
        }
    }

    void reconcile() {
        if (level == null) {
            return;
        }
        // The periodic pass also catches changes to connection NBT without a block write.
        if (level.getGameTime() % 20 == 0) {
            if (stations.removeIf(pos -> level.hasChunkAt(pos) && level.isEmptyBlock(pos))) {
                sync();
            }
            pending.addAll(points);
        }
        for (BlockPos pos : Set.copyOf(pending)) {
            if (points.contains(pos) && level.hasChunkAt(pos)
                    && (!(level.getBlockState(pos).getBlock() instanceof TerminalBlock)
                        || !(level.getBlockEntity(pos) instanceof Terminal terminal) || !terminal.belongsTo(this))) {
                remove(pos);
            }
        }
        pending.clear();
    }

    void restoreReceivers() {
        for (BlockPos pos : points()) {
            if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof Terminal terminal
                    && terminal.belongsTo(this)) {
                terminal.restore();
            }
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel world) {
            HubPosts.loaded(world, this);
            pending.addAll(points);
            watchPoints();
        }
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel world) {
            HubPosts.unloaded(world, this);
        }
        if (watch != null) {
            watch.close();
            watch = null;
        }
        pending.clear();
        super.setRemoved();
    }

    private void sync() {
        setChanged();
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        tag.putUUID("Hub", id);
        tag.putLongArray("Points", offsets(points));
        if (!stations.isEmpty()) {
            tag.putLongArray("Stations", offsets(stations));
        }
    }

    private long[] offsets(Set<BlockPos> cells) {
        return cells.stream().map(pos -> pos.subtract(worldPosition)).mapToLong(BlockPos::asLong).toArray();
    }

    private void restore(Set<BlockPos> cells, long[] offsets) {
        cells.clear();
        Arrays.stream(offsets).mapToObj(BlockPos::of).map(worldPosition::offset).forEach(cells::add);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        if (tag.hasUUID("Hub")) {
            id = tag.getUUID("Hub");
        }
        restore(points, tag.getLongArray("Points"));
        restore(stations, tag.getLongArray("Stations"));
        pending.addAll(points);
        if (watch != null) {
            watchPoints();
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        return saveWithoutMetadata(lookup);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

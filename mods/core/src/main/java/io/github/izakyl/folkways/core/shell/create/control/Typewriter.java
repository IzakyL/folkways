package io.github.izakyl.folkways.core.shell.create.control;

import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
        if (level == null || !level.hasChunkAt(pos)
                || !WorldSpaces.containing(level, worldPosition).map(WorldSpaces.Frame::id)
                    .equals(WorldSpaces.containing(level, pos).map(WorldSpaces.Frame::id))
                || !(level.getBlockEntity(pos) instanceof Terminal terminal)) {
            return;
        }
        terminal.validateOwner();
        if (terminal.unbound() && points.add(pos.immutable())) {
            if (level instanceof ServerLevel world) {
                HubPosts.loaded(world, this);
            }
            terminal.attach(this);
            watchPoints();
            sync();
        }
    }

    void remove(BlockPos pos) {
        if (points.remove(pos)) {
            watchPoints();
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
        tag.putLongArray("Points", points.stream().map(pos -> pos.subtract(worldPosition))
            .mapToLong(BlockPos::asLong).toArray());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        if (tag.hasUUID("Hub")) {
            id = tag.getUUID("Hub");
        }
        points.clear();
        Arrays.stream(tag.getLongArray("Points")).mapToObj(BlockPos::of).map(worldPosition::offset)
            .forEach(points::add);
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

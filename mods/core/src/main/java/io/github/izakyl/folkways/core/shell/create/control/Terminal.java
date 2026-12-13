package io.github.izakyl.folkways.core.shell.create.control;

import com.simibubi.create.content.redstone.link.RedstoneLinkBlock;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class Terminal extends BlockEntity {
    static final ResourceLocation RECEIVER = ResourceLocation.fromNamespaceAndPath("create", "redstone_link");
    private static final long HUB = Interests.register("terminal_hub",
        state -> state.getBlock() instanceof TypewriterBlock);
    private BlockWatch.Handle ownerWatch;
    private boolean ownerDirty = true;
    private boolean loaded;

    private BlockPos owner;
    private UUID hubId;
    private Mob writer;
    private Integer sandboxOutput;
    private Integer automaticOutput;
    private int levelSet;
    private int published = -1;

    public Terminal(BlockPos pos, BlockState state) {
        super(ControlHub.TERMINAL_ENTITY.get(), pos, state);
    }

    boolean unbound() {
        return owner == null;
    }

    boolean belongsTo(Typewriter hub) {
        return hub.getBlockPos().equals(owner) && hub.id().equals(hubId);
    }

    Optional<Typewriter> hub() {
        if (level == null || owner == null || !level.hasChunkAt(owner)
                || !(level.getBlockState(owner).getBlock() instanceof TypewriterBlock)
                || !(level.getBlockEntity(owner) instanceof Typewriter hub)
                || !belongsTo(hub) || !hub.connected(worldPosition)) {
            return Optional.empty();
        }
        return Optional.of(hub);
    }

    void attach(Typewriter hub) {
        owner = hub.getBlockPos();
        hubId = hub.id();
        watchOwner();
        setChanged();
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        publish();
    }

    boolean staffedBy(Mob resident) {
        return resident != null && resident.isAlive() && resident.level() == level && resident.isPassenger()
            && level instanceof ServerLevel world && hub().filter(hub ->
                PackageNetworks.get().isSeat(world, hub.seat())
                    && PackageNetworks.get().sitting(world, hub.seat()).filter(resident.getUUID()::equals).isPresent())
                .isPresent();
    }

    void automatic(Integer value) {
        automaticOutput = value;
        publish();
    }

    int output() {
        if (automaticOutput != null) {
            return automaticOutput;
        }
        if (sandboxOutput != null) {
            return sandboxOutput;
        }
        return levelSet != 0 && staffedBy(writer) ? levelSet : 0;
    }

    public int signal() {
        if (level != null && level.isClientSide() && published >= 0) {
            return published;
        }
        return output();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel) {
            loaded = true;
            watchOwner();
        }
    }

    private void watchOwner() {
        ownerDirty = true;
        if (!(level instanceof ServerLevel world)) {
            return;
        }
        if (ownerWatch != null) {
            ownerWatch.close();
            ownerWatch = null;
        }
        if (owner != null) {
            ownerWatch = BlockWatch.immediate(world, BlockWatch.Shape.cells(List.of(owner)), HUB,
                changes -> ownerDirty = true);
        }
    }

    @Override
    public void setRemoved() {
        loaded = false;
        if (ownerWatch != null) {
            ownerWatch.close();
            ownerWatch = null;
        }
        super.setRemoved();
    }

    /** Drives a copied terminal during an assistant probe. */
    public boolean probeOutput(ServerLevel sandbox, int value) {
        if (level != sandbox || !sandbox.dimension().location().toString().equals("folkways_assistant:sandbox")
            || value < 0 || value > 15) {
            return false;
        }
        sandboxOutput = value;
        publish();
        return true;
    }

    void output(Mob resident, int value) {
        writer = resident;
        levelSet = value;
        publish();
    }

    void restore() {
        var facing = getBlockState().getValue(TerminalBlock.FACING);
        level.setBlockAndUpdate(worldPosition, BuiltInRegistries.BLOCK.get(RECEIVER).defaultBlockState()
            .setValue(RedstoneLinkBlock.FACING, facing).setValue(RedstoneLinkBlock.RECEIVER, true));
        if (level.getBlockEntity(worldPosition) instanceof RedstoneLinkBlockEntity receiver) {
            // Create constructs the receiver's deferred link behaviour on the first NBT read.
            receiver.readClient(new CompoundTag(), level.registryAccess());
        }
    }

    void validateOwner() {
        ownerDirty = true;
        reconcile();
    }

    void reconcile() {
        if (level == null) {
            return;
        }
        if (ownerDirty || level.getGameTime() % 20 == 0) {
            ownerDirty = false;
            // The fallback catches ownership NBT changes that do not write a block state.
            if (owner != null && level.hasChunkAt(owner) && hub().isEmpty()) {
                restore();
                return;
            }
        }
        if (writer != null && !staffedBy(writer)) {
            writer = null;
            levelSet = 0;
        }
        publish();
    }

    private void publish() {
        int strength = signal();
        if (strength != published) {
            published = strength;
            var state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            level.updateNeighborsAt(worldPosition, state.getBlock());
            var attached = worldPosition.relative(state.getValue(TerminalBlock.FACING).getOpposite());
            level.updateNeighborsAt(attached, state.getBlock());
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        if (owner != null) {
            tag.putLong("OwnerOffset", owner.subtract(worldPosition).asLong());
            tag.putUUID("Hub", hubId);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        owner = tag.hasUUID("Hub") ? worldPosition.offset(BlockPos.of(tag.getLong("OwnerOffset"))) : null;
        hubId = owner == null ? null : tag.getUUID("Hub");
        if (loaded) {
            watchOwner();
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        var tag = saveWithoutMetadata(lookup);
        tag.putInt("Signal", signal());
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider lookup) {
        super.handleUpdateTag(tag, lookup);
        published = tag.getInt("Signal");
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;

public final class LauncherBlockEntity extends BlockEntity {
    private static final int RELOAD_INTERVAL = 40;

    private boolean powered;
    private int opening;
    private StructureBlockInfo contained;

    public LauncherBlockEntity(BlockPos at, BlockState state) {
        super(DropPodContent.LAUNCHER_ENTITY.get(), at, state);
    }

    public StructureBlockInfo contained() {
        return contained;
    }

    public boolean accepts(BlockState state) {
        return contained == null && state.getBlock() instanceof PodBlock;
    }

    public boolean load(StructureBlockInfo info) {
        if (!accepts(info.state())) return false;
        contained = new StructureBlockInfo(worldPosition, info.state(), info.nbt() == null ? null : info.nbt().copy());
        sync();
        if (level instanceof ServerLevel server && PodBlock.lower(info.state())) {
            DropPodEntity.byStoredSeat(server, contained).ifPresent(pod -> pod.dockAt(server, worldPosition));
        }
        return true;
    }

    public void clear() {
        contained = null;
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public boolean loaded() {
        return DropPodLauncher.lower(getBlockState()) && contained != null && PodBlock.lower(contained.state())
            && level != null && level.getBlockEntity(worldPosition.above()) instanceof LauncherBlockEntity upper
            && upper.contained != null && !PodBlock.lower(upper.contained.state())
            && upper.contained.state().is(contained.state().getBlock())
            && upper.contained.state().getValue(DropPodLauncher.FACING) == contained.state().getValue(DropPodLauncher.FACING);
    }

    public Optional<DropPodEntity> pod() {
        return level instanceof ServerLevel server ? DropPodEntity.byStoredSeat(server, contained) : Optional.empty();
    }

    public boolean blocked() {
        BlockPos below = worldPosition.below();
        return level != null && !level.getBlockState(below).getCollisionShape(level, below).isEmpty();
    }

    private Vec3 start() {
        return WorldSpaces.containing(level, worldPosition)
            .map(frame -> frame.toWorld(Vec3.atBottomCenterOf(frame.local(worldPosition)).add(0, .125, 0)))
            .orElse(Vec3.atBottomCenterOf(worldPosition).add(0, .125, 0));
    }

    private Vec3 velocity() {
        return WorldSpaces.containing(level, worldPosition).map(frame -> {
            Vec3 local = Vec3.atBottomCenterOf(frame.local(worldPosition));
            return frame.toWorld(local.add(0, -1, 0)).subtract(frame.toWorld(local)).scale(PodFlight.EJECTION_SPEED)
                .add(frame.velocity(local));
        }).orElse(new Vec3(0, -PodFlight.EJECTION_SPEED, 0));
    }

    public Vec3 landing() {
        return level instanceof ServerLevel server ? PodFlight.landing(server, start(), velocity(), WorldSpaces.at(server, worldPosition)) : start();
    }

    public float openness(float partial) {
        return Math.max(0, Math.min(1, (opening - partial) / 2));
    }

    public void fire() {
        if (!DropPodLauncher.lower(getBlockState())) {
            if (level != null && level.getBlockEntity(worldPosition.below()) instanceof LauncherBlockEntity lower) lower.fire();
            return;
        }
        opening = 8;
        setChanged();
        if (!(level instanceof ServerLevel server)) return;
        server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        if (!loaded()) return;
        PodBlock.Kind kind = ((PodBlock) contained.state().getBlock()).kind();
        String cargo = contained.nbt() == null ? "" : contained.nbt().getString("cargo");
        DropPodEntity entity = pod().orElseGet(() -> DropPodEntity.createDocked(server, worldPosition, kind, cargo));
        if (entity == null) return;
        if (kind == PodBlock.Kind.SUPPLY && contained.nbt() != null) {
            entity.loadSupplies(contained.nbt(), contained.state().getValue(DropPodLauncher.FACING));
        }
        Vec3 start = start();
        Vec3 velocity = velocity();
        clear();
        if (server.getBlockEntity(worldPosition.above()) instanceof LauncherBlockEntity upper) upper.clear();
        Facilities.colonyAt(server, WorldSpaces.at(server, worldPosition)).ifPresent(entity::owner);
        entity.launch(start, velocity, WorldSpaces.at(server, worldPosition));
    }

    void tick() {
        if (level == null || !DropPodLauncher.lower(getBlockState())) return;
        if (opening > 0) opening--;
        if (!(level instanceof ServerLevel server)) return;
        boolean signal = level.hasNeighborSignal(worldPosition) || level.hasNeighborSignal(worldPosition.above());
        if (signal && !powered) fire();
        if (powered != signal) {
            powered = signal;
            setChanged();
        }
        if (contained == null && opening == 0
            && (server.getGameTime() + worldPosition.hashCode()) % RELOAD_INTERVAL == 0 && !blocked()) {
            PodReload.tryLoad(server, this);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        tag.putBoolean("powered", powered);
        if (contained != null) {
            CompoundTag slot = new CompoundTag();
            slot.put("state", NbtUtils.writeBlockState(contained.state()));
            if (contained.nbt() != null) slot.put("data", contained.nbt().copy());
            tag.put("contained", slot);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        powered = tag.getBoolean("powered");
        opening = tag.getInt("opening");
        contained = null;
        if (tag.contains("contained")) {
            CompoundTag slot = tag.getCompound("contained");
            BlockState state = NbtUtils.readBlockState(lookup.lookupOrThrow(Registries.BLOCK), slot.getCompound("state"));
            if (accepts(state)) {
                contained = new StructureBlockInfo(worldPosition, state,
                    slot.contains("data") ? slot.getCompound("data") : null);
            }
        }
    }
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        CompoundTag tag = saveWithoutMetadata(lookup);
        tag.putInt("opening", opening);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}


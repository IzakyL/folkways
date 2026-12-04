package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class LauncherBlockEntity extends BlockEntity {
    private boolean powered;
    private int opening;

    public LauncherBlockEntity(BlockPos at, BlockState state) {
        super(DropPodContent.LAUNCHER_ENTITY.get(), at, state);
    }

    public boolean loaded() {
        return level != null && PodBlock.lower(level.getBlockState(worldPosition.above()));
    }

    public Optional<DropPodEntity> pod() {
        return level instanceof ServerLevel server ? DropPodEntity.at(server, worldPosition.above()) : Optional.empty();
    }

    public boolean blocked() {
        BlockPos below = worldPosition.below();
        return level != null && !level.getBlockState(below).getCollisionShape(level, below).isEmpty();
    }

    private Vec3 start() {
        return WorldSpaces.world(level, WorldSpaces.at(level, worldPosition.above()))
            .orElse(Vec3.atBottomCenterOf(worldPosition.above()));
    }

    private Vec3 velocity() {
        return WorldSpaces.containing(level, worldPosition).map(frame -> {
            Vec3 local = Vec3.atBottomCenterOf(frame.local(worldPosition.above()));
            return frame.toWorld(local.add(0, -1, 0)).subtract(frame.toWorld(local)).scale(.8)
                .add(frame.velocity(local));
        }).orElse(new Vec3(0, -.8, 0));
    }

    public Vec3 landing() {
        return level instanceof ServerLevel server ? PodFlight.landing(server, start(), velocity()) : start();
    }

    public void fire() {
        opening = 8;
        setChanged();
        if (!(level instanceof ServerLevel server) || !loaded()) return;
        BlockPos lower = worldPosition.above();
        PodBlock.Kind kind = ((PodBlock) server.getBlockState(lower).getBlock()).kind();
        DropPodEntity entity = pod().orElseGet(() -> DropPodEntity.createDocked(server, lower, kind, ""));
        Vec3 start = start();
        Vec3 velocity = velocity();
        server.setBlock(lower, Blocks.AIR.defaultBlockState(), 3);
        if (server.getBlockState(lower.above()).getBlock() instanceof PodBlock) {
            server.setBlock(lower.above(), Blocks.AIR.defaultBlockState(), 3);
        }
        if (entity != null) entity.launch(start, velocity);
    }

    void tick() {
        if (level == null) return;
        boolean signal = level.hasNeighborSignal(worldPosition);
        if (signal && !powered) fire();
        if (powered != signal) {
            powered = signal;
            setChanged();
        }
        if (opening > 0) opening--;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        tag.putBoolean("powered", powered);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        powered = tag.getBoolean("powered");
    }
}

package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemStackHandler;

public final class LauncherBlockEntity extends BlockEntity {
    public static final int RANGE = 160;
    private UUID seat;
    private final ItemStackHandler ammunition = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.is(DropPodContent.POD.get());
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            if (level != null && !level.isClientSide()) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return passenger().isPresent() ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
        }
    };

    public LauncherBlockEntity(BlockPos at, BlockState state) {
        super(DropPodContent.LAUNCHER_ENTITY.get(), at, state);
    }

    public ItemStackHandler ammunition() {
        return ammunition;
    }

    public boolean loaded() {
        return !ammunition.getStackInSlot(0).isEmpty();
    }

    public Optional<DropPodEntity> passenger() {
        return seatEntity().filter(entity -> entity.getFirstPassenger() != null);
    }

    public Optional<DropPodEntity> seatEntity() {
        return level instanceof ServerLevel server && seat != null && server.getEntity(seat) instanceof DropPodEntity pod
            && pod.docked() ? Optional.of(pod) : Optional.empty();
    }

    public Vec3 world(double height) {
        var point = Vec3.atBottomCenterOf(worldPosition).add(0, height, 0);
        return WorldSpaces.containing(level, worldPosition)
            .map(frame -> frame.toWorld(point.subtract(Vec3.atLowerCornerOf(frame.storageOrigin()))))
            .orElse(point);
    }

    public boolean blocked() {
        for (int i = 1; i <= 5; i++) {
            BlockPos cell = worldPosition.above(i);
            if (!level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) return true;
        }
        return false;
    }

    public Vehicles.Result launch(Vec3 target, PodPayload payload) {
        if (!(level instanceof ServerLevel server)) return Vehicles.Result.refused("unavailable");
        if (!loaded()) return Vehicles.Result.refused("drop_pod_no_ammo");
        if (payload instanceof PodPayload.Crew && passenger().isEmpty()) {
            return Vehicles.Result.refused("drop_pod_no_crew");
        }
        if (payload instanceof PodPayload.Supply && passenger().isPresent()) {
            return Vehicles.Result.refused("occupied");
        }
        Vec3 start = world(3);
        if (Math.hypot(target.x - start.x, target.z - start.z) > RANGE) {
            return Vehicles.Result.refused("drop_pod_range");
        }
        if (blocked()) return Vehicles.Result.refused("drop_pod_blocked");
        DropPodEntity pod = seatEntity().orElseGet(() -> createSeat(server));
        if (pod == null || !pod.launch(start, target, payload)) return Vehicles.Result.refused("destination");
        ammunition.setStackInSlot(0, ItemStack.EMPTY);
        seat = null;
        setChanged();
        return Vehicles.Result.success();
    }

    private DropPodEntity createSeat(ServerLevel server) {
        DropPodEntity pod = DropPodContent.POD_ENTITY.get().create(server);
        if (pod == null) return null;
        pod.dock(WorldSpaces.at(server, worldPosition), world(0));
        if (!server.addFreshEntity(pod)) return null;
        seat = pod.getUUID();
        setChanged();
        return pod;
    }

    void tick() {
        if (level instanceof ServerLevel server && seat == null) createSeat(server);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        tag.put("ammunition", ammunition.serializeNBT(lookup));
        if (seat != null) tag.putUUID("seat", seat);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        ammunition.deserializeNBT(lookup, tag.getCompound("ammunition"));
        seat = tag.hasUUID("seat") ? tag.getUUID("seat") : null;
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

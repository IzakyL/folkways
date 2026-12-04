package io.github.izakyl.folkways.vanilla.droppod;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The lower half keeps the identity of its seat even while Create transports its NBT. */
public final class PodBlockEntity extends BlockEntity {
    private UUID seat;
    private String cargo = "";

    public PodBlockEntity(BlockPos pos, BlockState state) {
        super(DropPodContent.POD_BLOCK_ENTITY.get(), pos, state);
    }

    public void bind(DropPodEntity pod) {
        seat = pod.getUUID();
        cargo = pod.cargo();
        setChanged();
    }

    public UUID seat() {
        return seat;
    }

    public String cargo() {
        return cargo;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        if (seat != null) tag.putUUID("seat", seat);
        tag.putString("cargo", cargo);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        seat = tag.hasUUID("seat") ? tag.getUUID("seat") : null;
        cargo = tag.getString("cargo");
    }
}

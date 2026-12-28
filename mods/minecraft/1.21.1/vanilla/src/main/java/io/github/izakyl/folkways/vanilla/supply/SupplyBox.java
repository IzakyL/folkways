package io.github.izakyl.folkways.vanilla.supply;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

public final class SupplyBox extends SupplyStorage {
    public SupplyBox(BlockPos at, BlockState state) {
        super(at, state);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        writeSupply(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        readSupply(tag);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        CompoundTag tag = saveWithoutMetadata(lookup);
        tag.remove("generated");
        return tag;
    }
}

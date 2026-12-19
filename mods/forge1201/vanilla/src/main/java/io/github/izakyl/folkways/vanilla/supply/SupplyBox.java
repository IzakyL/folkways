package io.github.izakyl.folkways.vanilla.supply;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

public final class SupplyBox extends SupplyStorage {
    public SupplyBox(BlockPos at, BlockState state) {
        super(at, state);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        writeSupply(tag);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        readSupply(tag);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = saveWithoutMetadata();
        tag.remove("generated");
        return tag;
    }
}

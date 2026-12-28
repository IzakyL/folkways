package io.github.izakyl.folkways.vanilla.cookery.stockpot;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.StockpotBlockEntity;
import io.github.izakyl.folkways.core.world.api.BlockEntityData;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

record StockpotBefore(BlockPos at, BlockState state, CompoundTag contents) {

    static StockpotBefore of(ServerLevel level, StockpotBlockEntity pot) {
        // Force even an empty persistent-data compound into the snapshot, so a new claim is undone on failure.
        PersistentTags.get(pot);
        return new StockpotBefore(pot.getBlockPos(), pot.getBlockState(),
            BlockEntityData.save(level.registryAccess(), pot));
    }

    void restore(ServerLevel level) {
        level.setBlockAndUpdate(at, state);
        if (level.getBlockEntity(at) instanceof StockpotBlockEntity pot) {
            BlockEntityData.load(level.registryAccess(), pot, contents.copy());
            pot.setChanged();
            level.sendBlockUpdated(at, state, state, 3);
        }
    }
}

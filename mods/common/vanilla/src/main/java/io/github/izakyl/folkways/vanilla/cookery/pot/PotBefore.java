package io.github.izakyl.folkways.vanilla.cookery.pot;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.PotBlockEntity;
import io.github.izakyl.folkways.core.world.api.BlockEntityData;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

record PotBefore(BlockPos at, BlockState state, CompoundTag contents) {
    static PotBefore of(ServerLevel level, PotBlockEntity pot) {
        PersistentTags.get(pot);
        return new PotBefore(pot.getBlockPos(), pot.getBlockState(), BlockEntityData.save(level.registryAccess(), pot));
    }

    void restore(ServerLevel level) {
        level.setBlockAndUpdate(at, state);
        if (level.getBlockEntity(at) instanceof PotBlockEntity pot) {
            BlockEntityData.load(level.registryAccess(), pot, contents.copy());
            pot.setChanged();
            level.sendBlockUpdated(at, state, state, 3);
        }
    }
}

package io.github.izakyl.folkways.core.shell.create.build;

import com.simibubi.create.foundation.utility.BlockHelper;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

final class SchematicData {
    private SchematicData() {
    }

    @Nullable
    static CompoundTag prepare(Level level, BlockState state, @Nullable BlockEntity entity) {
        return BlockHelper.prepareBlockEntityData(level, state, entity);
    }

    @Nullable
    static BlockEntity load(Level level, BlockPos pos, BlockState state, CompoundTag data) {
        return BlockEntity.loadStatic(pos, state, data, level.registryAccess());
    }
}

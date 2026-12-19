package io.github.izakyl.folkways.core.build;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

final class SchematicData {
    private SchematicData() { }

    static CompoundTag save(Level level, BlockEntity entity) {
        return entity.saveWithFullMetadata(level.registryAccess());
    }

    static void load(Level level, BlockEntity entity, CompoundTag data) {
        entity.loadWithComponents(data, level.registryAccess());
    }
}

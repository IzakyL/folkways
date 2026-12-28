package io.github.izakyl.folkways.core.world.api;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueInput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BlockEntityData {
    private static final Logger LOGGER = LoggerFactory.getLogger(BlockEntityData.class);

    private BlockEntityData() {
    }

    public static CompoundTag save(HolderLookup.Provider registries, BlockEntity entity) {
        return entity.saveWithFullMetadata(registries);
    }

    public static CompoundTag saveWithoutMetadata(HolderLookup.Provider registries, BlockEntity entity) {
        return entity.saveWithoutMetadata(registries);
    }

    public static void load(HolderLookup.Provider registries, BlockEntity entity, CompoundTag data) {
        try (var problems = new ProblemReporter.ScopedCollector(entity.problemPath(), LOGGER)) {
            entity.loadWithComponents(TagValueInput.create(problems, registries, data));
        }
    }
}

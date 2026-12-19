package io.github.izakyl.folkways.core.world.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.TagValueOutput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class EntitySnapshot {
    private static final Logger LOGGER = LoggerFactory.getLogger(EntitySnapshot.class);

    private EntitySnapshot() {
    }

    public static boolean save(Entity entity, CompoundTag target) {
        try (var problems = new ProblemReporter.ScopedCollector(entity.problemPath(), LOGGER)) {
            var output = TagValueOutput.createWithContext(problems, entity.registryAccess());
            if (!entity.save(output)) return false;
            target.merge(output.buildResult());
            return true;
        }
    }

    public static CompoundTag saveWithoutId(Entity entity) {
        try (var problems = new ProblemReporter.ScopedCollector(entity.problemPath(), LOGGER)) {
            var output = TagValueOutput.createWithContext(problems, entity.registryAccess());
            entity.saveWithoutId(output);
            return output.buildResult();
        }
    }
}

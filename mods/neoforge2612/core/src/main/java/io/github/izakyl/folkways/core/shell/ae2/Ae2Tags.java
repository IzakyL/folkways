package io.github.izakyl.folkways.core.shell.ae2;

import appeng.api.stacks.AEKey;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class Ae2Tags {
    private static final Logger LOGGER = LoggerFactory.getLogger(Ae2Tags.class);

    private Ae2Tags() {
    }

    static String definition(AEKey key, RegistryAccess registries) {
        try (var problems = new ProblemReporter.ScopedCollector(LOGGER)) {
            var output = TagValueOutput.createWithContext(problems, registries);
            key.toTag(output);
            return output.buildResult().toString();
        }
    }

    static AEKey read(RegistryAccess registries, CompoundTag data) {
        try (var problems = new ProblemReporter.ScopedCollector(LOGGER)) {
            return AEKey.fromTagGeneric(TagValueInput.create(problems, registries, data));
        }
    }
}

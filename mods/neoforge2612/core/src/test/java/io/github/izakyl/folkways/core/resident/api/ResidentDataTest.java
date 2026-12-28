package io.github.izakyl.folkways.core.resident.api;

import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class ResidentDataTest {
    @Test
    public void roundTripPreservesRootFieldsAndRegistryContext() {
        var registries = HolderLookup.Provider.create(Stream.empty());
        var resident = new ResidentData() {
            int count = 4;

            public CompoundTag serializeNBT(HolderLookup.Provider provider) {
                assertSame(registries, provider);
                var tag = new CompoundTag();
                tag.putInt("Count", count);
                return tag;
            }

            public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
                assertSame(registries, provider);
                count = tag.getInt("Count").orElseThrow();
            }
        };
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        resident.serialize(output);
        var saved = output.buildResult();
        assertEquals(4, saved.getInt("Count").orElseThrow().intValue());
        resident.count = 0;
        resident.deserialize(TagValueInput.create(ProblemReporter.DISCARDING, registries, saved));
        assertEquals(4, resident.count);
    }
}

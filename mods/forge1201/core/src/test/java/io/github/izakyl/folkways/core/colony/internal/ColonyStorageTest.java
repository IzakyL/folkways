package io.github.izakyl.folkways.core.colony.internal;

import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.base.persist.upgrade.DataVersion;
import io.github.izakyl.folkways.core.colony.api.ForgeSites;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;

import static org.junit.Assert.*;

public class ColonyStorageTest {
    @Test
    public void housingSurvivesReloadAndChangesMarkTheLoadedRegistryDirty() {
        var data = new ColonyData();
        var resident = UUID.randomUUID();
        var bed = new BlockPos(-2, 1, 4);
        new ForgeSites(data.works()).house(bed, resident);
        var raw = Writer.of()
            .children("colonies", List.of(data), colony -> colony.save(new CompoundTag()))
            .uuids("razed", List.of()).tag();
        raw.putInt("schemaVersion", DataVersion.CURRENT);

        var registry = ColonyRegistry.load(raw);
        var restored = new ForgeSites(registry.find(data.colonyId()).orElseThrow().works());
        assertEquals(resident, restored.resident(bed));
        assertFalse(registry.isDirty());
        restored.house(bed, null);
        assertNull(restored.resident(bed));
        assertTrue(registry.isDirty());
        var reloaded = ColonyRegistry.load(registry.save(new CompoundTag()));
        assertNull(new ForgeSites(reloaded.find(data.colonyId()).orElseThrow().works()).resident(bed));
    }
}

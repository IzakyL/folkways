package io.github.izakyl.folkways.core.colony.api;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;

import static org.junit.Assert.*;

public class ColoniesTest {
    @Test
    public void territoriesNeverShareAStorageSite() {
        var registry = new Colonies();
        var owner = UUID.randomUUID();
        var first = registry.found(owner, BlockPos.ZERO).orElseThrow();
        assertTrue(registry.found(owner, new BlockPos(128, 0, 0)).isEmpty());
        var second = registry.found(owner, new BlockPos(129, 0, 0)).orElseThrow();

        assertSame(first, registry.nearest(new BlockPos(64, 0, 0)).orElseThrow());
        assertSame(second, registry.nearest(new BlockPos(65, 0, 0)).orElseThrow());
        assertTrue(registry.nearest(new BlockPos(-65, 0, 0)).isEmpty());
    }

    @Test
    public void housingSurvivesReloadAndChangesMarkTheLoadedRegistryDirty() {
        var registry = new Colonies();
        var owner = UUID.randomUUID();
        var resident = UUID.randomUUID();
        var bed = new BlockPos(-2, 1, 4);
        var colony = registry.found(owner, BlockPos.ZERO).orElseThrow();
        colony.house(bed, resident);

        var reloaded = Colonies.load(registry.save(new CompoundTag()));
        var restored = reloaded.find(colony.id()).orElseThrow();
        assertEquals(owner, restored.owner());
        assertEquals(resident, restored.resident(bed));
        assertFalse(reloaded.isDirty());
        restored.house(bed, null);
        assertNull(restored.resident(bed));
        assertTrue(reloaded.isDirty());
    }
}

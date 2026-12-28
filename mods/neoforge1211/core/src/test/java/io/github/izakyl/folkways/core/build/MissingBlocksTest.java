package io.github.izakyl.folkways.core.build;

import static org.junit.Assert.assertEquals;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

public final class MissingBlocksTest {

    @Test
    public void paletteCollectsEveryMissingIdOnce() {
        CompoundTag file = new CompoundTag();
        ListTag palette = new ListTag();
        for (String id : List.of("missing:z", "minecraft:stone", "missing:a", "missing:z")) {
            CompoundTag state = new CompoundTag();
            state.putString("Name", id);
            palette.add(state);
        }
        file.put("palette", palette);
        assertEquals(List.of(ResourceLocation.parse("missing:a"), ResourceLocation.parse("missing:z")),
            MissingBlocks.palette(file, id -> id.getNamespace().equals("minecraft")));
    }
}

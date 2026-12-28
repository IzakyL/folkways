package io.github.izakyl.folkways.core.world.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.Test;

public final class CopiedIdsTest {

    @Test
    public void repeatedReferencesKeepTheirIdentityAcrossRepresentations() {
        UUID original = UUID.randomUUID();
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", original);
        tag.putLong("ownerMost", original.getMostSignificantBits());
        tag.putLong("ownerLeast", original.getLeastSignificantBits());
        ListTag links = new ListTag();
        links.add(StringTag.valueOf(original.toString()));
        tag.put("links", links);

        CopiedIds ids = new CopiedIds();
        CompoundTag copy = ids.retag(tag);
        UUID fresh = copy.getUUID("id");
        assertNotEquals(original, fresh);
        assertEquals(original, tag.getUUID("id"));
        assertEquals(original, ids.original(fresh).orElseThrow());
        assertEquals(fresh, new UUID(copy.getLong("ownerMost"), copy.getLong("ownerLeast")));
        assertEquals(StringTag.valueOf(fresh.toString()), ((ListTag) copy.get("links")).get(0));
    }
}

package io.github.izakyl.folkways.core.base;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Required;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.world.api.CopiedIds;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.StringTag;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class PersistenceTest {
    @Test
    public void copiedResidentReferencesPreserveIdentityAcrossNbtForms() {
        UUID id = UUID.randomUUID();
        var tag = Writer.of().uuid("resident", id).uuids("links", List.of(id))
            .longValue("ownerMost", id.getMostSignificantBits())
            .longValue("ownerLeast", id.getLeastSignificantBits()).tag();
        var copy = new CopiedIds().retag(tag);
        var mapped = Required.uuid(copy, "resident");
        assertNotEquals(id, mapped);
        assertEquals(id, Required.uuid(tag, "resident"));
        assertEquals(List.of(mapped), Reader.of(copy).requiredUuids("links"));
        assertEquals(mapped, new UUID(Required.longValue(copy, "ownerMost"), Required.longValue(copy, "ownerLeast")));
    }

    @Test
    public void requiredValuesRejectMixedListsAndWidening() {
        var tag = Writer.of().integer("count", 3).uuids("links", List.of(UUID.randomUUID())).tag();
        tag.getListOrEmpty("links").add(StringTag.valueOf("not an id"));
        assertThrows(IllegalArgumentException.class, () -> Reader.of(tag).requiredUuids("links"));
        assertThrows(IllegalArgumentException.class, () -> Required.longValue(tag, "count"));
        assertTrue(Reader.of(tag).longValue("count").isEmpty());
    }
}

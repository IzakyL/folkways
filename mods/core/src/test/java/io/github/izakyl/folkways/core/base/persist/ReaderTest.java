package io.github.izakyl.folkways.core.base.persist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;

public final class ReaderTest {

    // What Palladium's mixin makes of CompoundTag#getAllKeys.
    private static final class IdentityKeys extends CompoundTag {
        @Override
        public Set<String> getAllKeys() {
            return new ReferenceOpenHashSet<>(super.getAllKeys());
        }
    }

    @Test
    public void keysCompareByValueWhenTheCompoundsOwnSetComparesByIdentity() {
        CompoundTag tag = new IdentityKeys();
        tag.putInt(new String("entity"), 1);

        assertTrue(Reader.of(tag).keys().contains("entity"));
        assertEquals(Set.of("entity"), Reader.of(tag).keys());
    }
}

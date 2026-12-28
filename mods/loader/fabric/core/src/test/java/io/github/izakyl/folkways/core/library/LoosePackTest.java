package io.github.izakyl.folkways.core.library;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import net.minecraft.SharedConstants;
import net.minecraft.server.packs.repository.Pack;
import org.junit.Test;

public class LoosePackTest {
    @Test
    public void discoveryProvidesOneRequiredLibraryAboveTheBundledPacks() {
        SharedConstants.tryDetectVersion();
        var packs = new ArrayList<Pack>();
        LooseFolder.collect(packs::add);

        assertEquals(1, packs.size());
        var library = packs.get(0);
        assertEquals(LooseFolder.PACK_ID, library.getId());
        assertTrue(library.isRequired());
        assertEquals(Pack.Position.TOP, library.getDefaultPosition());
    }
}

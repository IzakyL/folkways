package io.github.izakyl.folkways.core.build.draft;

import static org.junit.Assert.assertEquals;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

public final class MissingPatternTest {

    @Test
    public void missingStatesAreCollectedWhileKnownStatesCanContinue() {
        var missing = new TreeSet<ResourceLocation>();
        List<String> drawn = List.of("missing:chair[facing=east]", "minecraft:stone", "missing:table",
                "missing:chair[facing=west]").stream()
            .filter(state -> !Vocabulary.missingState(state, id -> id.getNamespace().equals("minecraft"), missing))
            .toList();
        assertEquals(List.of("minecraft:stone"), drawn);
        assertEquals(List.of(PlatformIds.parse("missing:chair"), PlatformIds.parse("missing:table")),
            List.copyOf(missing));
    }
}

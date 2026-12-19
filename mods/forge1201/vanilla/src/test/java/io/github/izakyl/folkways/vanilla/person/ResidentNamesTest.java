package io.github.izakyl.folkways.vanilla.person;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.izakyl.folkways.vanilla.person.name.NamePool;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class ResidentNamesTest {
    @Test
    public void validatesBothNameListsAtTheDatapackBoundary() {
        var valid = NamePool.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"names\":[\"林\"]}"));
        assertEquals(new NamePool(List.of("林"), List.of()), valid.result().orElseThrow());
        assertTrue(NamePool.CODEC.encodeStart(JsonOps.INSTANCE,
            new NamePool(List.of(""), List.of())).error().isPresent());
        assertTrue(NamePool.CODEC.encodeStart(JsonOps.INSTANCE,
            new NamePool(List.of("Lin"), List.of("x".repeat(NamePool.MAX_LENGTH + 1)))).error().isPresent());
    }
}

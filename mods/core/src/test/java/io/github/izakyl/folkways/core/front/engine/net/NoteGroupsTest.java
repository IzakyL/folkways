package io.github.izakyl.folkways.core.front.engine.net;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class NoteGroupsTest {
    @Test
    public void shipsUseNumbersAfterZ() {
        assertEquals("A", NoteGroups.letter(0));
        assertEquals("Z", NoteGroups.letter(25));
        assertEquals("27", NoteGroups.letter(26));
    }
}

package io.github.izakyl.folkways.core.card.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.After;
import org.junit.Test;

public final class CardSyncTest {
    private final List<UUID> opened = new ArrayList<>();

    @After
    public void tearDown() {
        for (UUID facility : opened) {
            CardSync.recordWatch(null, facility, false);
        }
        opened.clear();
    }

    @Test
    public void closingBeforeAnyStatusSentDoesNotThrow() {
        UUID facility = UUID.randomUUID();
        CardSync.recordWatch(null, facility, false);
        assertTrue(CardSync.watched(null).isEmpty());

        opened.add(facility);
        CardSync.recordWatch(null, facility, true);
        assertEquals(Set.of(facility), CardSync.watched(null));

        CardSync.recordWatch(null, facility, false);
        assertTrue(CardSync.watched(null).isEmpty());
    }

    @Test
    public void watchedRespectsCapAndReopensAfterClose() {
        for (int i = 0; i < 16; i++) {
            UUID facility = UUID.randomUUID();
            opened.add(facility);
            CardSync.recordWatch(null, facility, true);
        }
        assertEquals(16, CardSync.watched(null).size());

        UUID extra = UUID.randomUUID();
        opened.add(extra);
        CardSync.recordWatch(null, extra, true);
        assertFalse(CardSync.watched(null).contains(extra));

        CardSync.recordWatch(null, opened.get(0), false);
        CardSync.recordWatch(null, extra, true);
        assertTrue(CardSync.watched(null).contains(extra));
        assertEquals(16, CardSync.watched(null).size());
    }
}

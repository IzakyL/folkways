package io.github.izakyl.folkways.core.plan.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.Test;

public class ClaimLedgerTest {

    private record Booking(String on, UUID owner, long amount) implements ClaimLedger.Booking<String> {
    }

    @Test
    public void releasingOneOwnerPreservesTheOthersAndEarlierSnapshots() {
        var ledger = new ClaimLedger<String, Booking>();
        var first = new Booking("rail", UUID.randomUUID(), 3);
        var second = new Booking("rail", UUID.randomUUID(), 4);
        ledger.take(first);
        ledger.take(second);
        var snapshot = ledger.snapshot();
        assertEquals(7, ledger.taken("rail"));
        ledger.release(first.owner());
        assertEquals(Map.of("rail", 4L), ledger.totals());
        assertEquals(List.of(first), snapshot.get(first.owner()));
        ledger.drop(second);
        ledger.drop(second);
        assertEquals(4, ledger.revision());
        assertTrue(ledger.totals().isEmpty());
    }
}

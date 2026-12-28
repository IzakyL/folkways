package io.github.izakyl.folkways.core.facility.internal;

import static io.github.izakyl.folkways.core.facility.api.control.Port.Operation.PUT;
import static io.github.izakyl.folkways.core.facility.api.control.Port.Operation.TAKE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.Collections;
import java.util.Iterator;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import org.junit.Test;

public class FabricTransfersTest {
    @Test
    public void simulationAbortsTheEntireOperationAndPartialTransfersConserveGoods() {
        var store = new Buffer();
        assertEquals(8, FabricTransfers.move(store, PUT, "oak", 12, true));
        assertEquals(0, store.amount);
        assertEquals(8, FabricTransfers.move(store, PUT, "oak", 12, false));
        assertEquals(0, FabricTransfers.move(store, TAKE, "spruce", 3, false));
        assertEquals(3, FabricTransfers.move(store, TAKE, "oak", 3, true));
        assertEquals(8, store.amount);
        assertEquals(3, FabricTransfers.move(store, TAKE, "oak", 3, false));
        assertEquals(5, store.amount);
        assertEquals(5, FabricTransfers.move(store, TAKE, "oak", 7, false));
        assertEquals(0, store.amount);
    }

    @Test
    public void cannotPromiseACommitInsideAnotherTransaction() {
        var store = new Buffer();
        try (var transaction = Transaction.openOuter()) {
            assertEquals(0, FabricTransfers.move(store, PUT, "oak", 1, false));
            transaction.commit();
        }
        assertEquals(0, store.amount);
    }

    @Test
    public void providerFailureRollsBack() {
        var store = new Buffer();
        assertThrows(IllegalStateException.class, () -> FabricTransfers.move(store, PUT, "fail", 4, false));
        assertEquals(0, store.amount);
    }

    // A transaction-aware storage with no addressable slot or exposed contents.
    private static final class Buffer extends SnapshotParticipant<Long> implements Storage<String> {
        private long amount;

        @Override
        protected Long createSnapshot() {
            return amount;
        }

        @Override
        protected void readSnapshot(Long snapshot) {
            amount = snapshot;
        }

        @Override
        public long insert(String resource, long requested, TransactionContext transaction) {
            updateSnapshots(transaction);
            long accepted = Math.min(8 - amount, requested);
            amount += accepted;
            if (resource.equals("fail")) throw new IllegalStateException("Failed after mutation");
            return accepted;
        }

        @Override
        public long extract(String resource, long requested, TransactionContext transaction) {
            if (!resource.equals("oak")) return 0;
            updateSnapshots(transaction);
            long taken = Math.min(amount, requested);
            amount -= taken;
            return taken;
        }

        @Override
        public Iterator<StorageView<String>> iterator() {
            return Collections.emptyIterator();
        }
    }
}

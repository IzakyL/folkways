package io.github.izakyl.folkways.core.facility.internal;

import static org.junit.Assert.assertEquals;

import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import org.junit.Test;

public class StorageSlotsTest {
    @Test
    public void emptyViewsKeepTheirOrderAndLargeCapacitiesDoNotOverflow() {
        var slots = new StorageSlots(List.of(new Empty(0), new Empty(16), new Empty(Long.MAX_VALUE)));
        assertEquals(3, slots.getSlots());
        assertEquals(0, slots.getSlotLimit(0));
        assertEquals(16, slots.getSlotLimit(1));
        assertEquals(Integer.MAX_VALUE, slots.getSlotLimit(2));
    }

    private record Empty(long capacity) implements StorageView<ItemVariant> {
        @Override
        public long getCapacity() {
            return capacity;
        }

        @Override
        public long getAmount() {
            return 0;
        }

        @Override
        public boolean isResourceBlank() {
            return true;
        }

        @Override
        public ItemVariant getResource() {
            return ItemVariant.blank();
        }

        @Override
        public long extract(ItemVariant item, long count, TransactionContext transaction) {
            return 0;
        }
    }
}

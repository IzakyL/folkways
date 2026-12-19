package io.github.izakyl.folkways.core.fabric;

import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;

/** A promised delivery moves in full or leaves both stores as they were. */
public final class FabricStores {
    private FabricStores() {
    }

    public static long count(Storage<ItemVariant> store, ItemSpec wanted) {
        long result = 0;
        for (var slot : store.nonEmptyViews()) {
            if (Goods.matches(slot.getResource().toStack(), wanted)) {
                result = Math.addExact(result, slot.getAmount());
            }
        }
        return result;
    }

    public static boolean deliver(Storage<ItemVariant> from, Storage<ItemVariant> to,
            ItemSpec wanted, long amount) {
        if (amount <= 0 || from == to) {
            return false;
        }
        try (var transaction = Transaction.openOuter()) {
            long moved = StorageUtil.move(from, to,
                variant -> Goods.matches(variant.toStack(), wanted), amount, transaction);
            if (moved != amount) {
                return false;
            }
            transaction.commit();
            return true;
        }
    }
}

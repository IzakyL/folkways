package io.github.izakyl.folkways.core.facility.internal;

import io.github.izakyl.folkways.core.facility.api.control.Port;
import java.util.function.ToLongFunction;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;

public final class FabricTransfers {
    private FabricTransfers() {
    }

    static <T> long move(Storage<T> storage, Port.Operation operation, T variant, long amount, boolean simulate) {
        return perform(amount, simulate, transaction -> switch (operation) {
            case PUT -> storage.insert(variant, amount, transaction);
            case TAKE -> storage.extract(variant, amount, transaction);
        });
    }

    public static long perform(long amount, boolean simulate, ToLongFunction<TransactionContext> transfer) {
        // A port promises a final transfer. It cannot join a transaction its caller could still roll back.
        if (amount <= 0 || Transaction.isOpen()) {
            return 0;
        }
        try (var transaction = Transaction.openOuter()) {
            long transferred = transfer.applyAsLong(transaction);
            if (transferred < 0 || transferred > amount) {
                throw new IllegalStateException("Fabric storage returned an invalid transfer amount: " + transferred);
            }
            if (!simulate && transferred > 0) {
                transaction.commit();
            }
            return transferred;
        }
    }
}

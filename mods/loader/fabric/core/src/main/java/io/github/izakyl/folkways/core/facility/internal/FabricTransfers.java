package io.github.izakyl.folkways.core.facility.internal;

import io.github.izakyl.folkways.core.facility.api.control.Port;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;

final class FabricTransfers {
    private FabricTransfers() {
    }

    static <T> long move(Storage<T> storage, Port.Operation operation, T variant, long amount, boolean simulate) {
        // A port promises a final transfer. It cannot join a transaction its caller could still roll back.
        if (amount <= 0 || Transaction.isOpen()) {
            return 0;
        }
        try (var transaction = Transaction.openOuter()) {
            long transferred = switch (operation) {
                case PUT -> storage.insert(variant, amount, transaction);
                case TAKE -> storage.extract(variant, amount, transaction);
            };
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

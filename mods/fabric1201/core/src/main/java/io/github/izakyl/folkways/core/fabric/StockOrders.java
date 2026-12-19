package io.github.izakyl.folkways.core.fabric;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

final class StockOrders extends StockLedger {
    static StockOrders get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(StockOrders::load, StockOrders::new, "folkways_preview_stores");
    }

    static StockOrders load(CompoundTag data) {
        StockOrders ledger = new StockOrders();
        ledger.readBookData(data);
        Reader reader = Reader.of(data);
        ledger.home = reader.blockPos("center").orElse(null);
        for (Reader entry : reader.requiredChildren("stores")) {
            ledger.orders.put(entry.blockPos("pos").orElseThrow(), entry.blob("target").map(ItemStack::of)
                .orElse(ItemStack.EMPTY));
        }
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag data) {
        writeBookData(data);
        Writer root = Writer.of(data);
        if (home != null) {
            root.blockPos("center", home);
        }
        return root.children("stores", orders.entrySet(), entry -> {
            Writer store = Writer.of().blockPos("pos", entry.getKey());
            if (!entry.getValue().isEmpty()) {
                store.blob("target", entry.getValue().save(new CompoundTag()));
            }
            return store.tag();
        }).tag();
    }
}

package io.github.izakyl.folkways.core.fabric;

import io.github.izakyl.folkways.core.base.StackIdentity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class StockOrders extends StockLedger {
    private static final SavedData.Factory<StockOrders> FACTORY =
        new SavedData.Factory<>(StockOrders::new, StockOrders::read, null);

    static StockOrders get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "folkways_preview_stores");
    }

    static StockOrders read(CompoundTag tag, HolderLookup.Provider registries) {
        var ledger = new StockOrders();
        if (tag.contains("center", Tag.TAG_LONG)) {
            ledger.home = BlockPos.of(tag.getLong("center"));
        }
        ListTag stores = tag.getList("stores", Tag.TAG_COMPOUND);
        for (int index = 0; index < stores.size(); index++) {
            CompoundTag store = stores.getCompound(index);
            if (store.contains("pos", Tag.TAG_LONG)) {
                ledger.orders.put(BlockPos.of(store.getLong("pos")),
                    StackIdentity.readOptional(registries, store.getCompound("target")));
            }
        }
        ledger.readBookData(tag);
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (home != null) {
            tag.putLong("center", home.asLong());
        }
        ListTag stores = new ListTag();
        orders.forEach((pos, target) -> {
            CompoundTag store = new CompoundTag();
            store.putLong("pos", pos.asLong());
            store.put("target", StackIdentity.saveOptional(registries, target));
            stores.add(store);
        });
        writeBookData(tag);
        tag.put("stores", stores);
        return tag;
    }
}

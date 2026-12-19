package io.github.izakyl.folkways.core.fabric;

import io.github.izakyl.folkways.preview.BookLedger;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

abstract class StockLedger extends BookLedger {
    void readBookData(CompoundTag data) {
        if (data.hasUUID("founder")) {
            founder = data.getUUID("founder");
        }
        for (long table : data.getLongArray("workshops")) {
            tables.add(BlockPos.of(table));
        }
        for (long bed : data.getLongArray("recruitedBeds")) {
            recruitedBeds.add(BlockPos.of(bed));
        }
    }

    void writeBookData(CompoundTag data) {
        if (founder != null) {
            data.putUUID("founder", founder);
        }
        data.putLongArray("workshops", tables.stream().mapToLong(BlockPos::asLong).toArray());
        data.putLongArray("recruitedBeds", recruitedBeds.stream().mapToLong(BlockPos::asLong).toArray());
    }
}

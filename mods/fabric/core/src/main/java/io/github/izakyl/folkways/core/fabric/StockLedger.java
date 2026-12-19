package io.github.izakyl.folkways.core.fabric;

import io.github.izakyl.folkways.preview.StorageCommands;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

abstract class StockLedger extends SavedData implements StorageCommands.StoreTargets {
    final Map<BlockPos, ItemStack> orders = new LinkedHashMap<>();
    BlockPos home;
    UUID founder;
    final Set<BlockPos> recruitedBeds = new HashSet<>();

    void readBookData(CompoundTag data) {
        if (data.hasUUID("founder")) {
            founder = data.getUUID("founder");
        }
        for (long bed : data.getLongArray("recruitedBeds")) {
            recruitedBeds.add(BlockPos.of(bed));
        }
    }

    void writeBookData(CompoundTag data) {
        if (founder != null) {
            data.putUUID("founder", founder);
        }
        data.putLongArray("recruitedBeds", recruitedBeds.stream().mapToLong(BlockPos::asLong).toArray());
    }

    @Override
    public boolean found(BlockPos pos) {
        if (home != null) {
            return false;
        }
        home = pos.immutable();
        setDirty();
        return true;
    }

    @Override
    public BlockPos center() {
        return home;
    }

    @Override
    public Map<BlockPos, ItemStack> targets() {
        return Collections.unmodifiableMap(orders);
    }

    @Override
    public boolean register(BlockPos pos) {
        if (home == null || home.distSqr(pos) > 64 * 64 || orders.putIfAbsent(pos.immutable(), ItemStack.EMPTY) != null) {
            return false;
        }
        setDirty();
        return true;
    }

    @Override
    public boolean unregister(BlockPos pos) {
        if (orders.remove(pos) == null) {
            return false;
        }
        setDirty();
        return true;
    }

    @Override
    public boolean stock(BlockPos pos, ItemStack target) {
        if (orders.replace(pos, target.copy()) == null) {
            return false;
        }
        setDirty();
        return true;
    }
}

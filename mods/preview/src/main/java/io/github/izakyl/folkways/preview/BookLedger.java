package io.github.izakyl.folkways.preview;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

public abstract class BookLedger extends SavedData implements StorageCommands.StoreTargets {
    protected final Map<BlockPos, ItemStack> orders = new LinkedHashMap<>();
    protected BlockPos home;
    protected UUID founder;
    protected final Set<BlockPos> recruitedBeds = new HashSet<>();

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

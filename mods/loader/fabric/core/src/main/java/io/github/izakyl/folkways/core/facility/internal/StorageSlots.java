package io.github.izakyl.folkways.core.facility.internal;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Preserve the provider's view order, including empty slots, for a single lookup. */
public final class StorageSlots {
    private final List<StorageView<ItemVariant>> slots = new ArrayList<>();

    public StorageSlots(Iterable<? extends StorageView<ItemVariant>> storage) {
        storage.forEach(slots::add);
    }

    public static StorageSlots find(ServerLevel level, BlockPos pos, Direction side) {
        if (!level.isLoaded(pos)) {
            return null;
        }
        var storage = ItemStorage.SIDED.find(level, pos, side);
        return storage == null ? null : new StorageSlots(storage);
    }

    public int getSlots() {
        return slots.size();
    }

    public int getSlotLimit(int slot) {
        return (int) Math.min(Integer.MAX_VALUE, slots.get(slot).getCapacity());
    }

    public ItemStack getStackInSlot(int slot) {
        var view = slots.get(slot);
        return view.isResourceBlank() ? ItemStack.EMPTY
            : view.getResource().toStack((int) Math.min(Integer.MAX_VALUE, view.getAmount()));
    }

    public static ItemStack insert(Storage<ItemVariant> target, ItemStack offered, boolean simulate) {
        if (offered.isEmpty()) {
            return ItemStack.EMPTY;
        }
        int count = offered.getCount();
        var variant = ItemVariant.of(offered);
        long moved = FabricTransfers.perform(count, simulate, tx -> target.insert(variant, count, tx));
        return offered.copyWithCount(count - Math.toIntExact(moved));
    }

    public ItemStack insertItem(int slot, ItemStack offered, boolean simulate) {
        if (slots.get(slot) instanceof SingleSlotStorage<ItemVariant> target) {
            return insert(target, offered, simulate);
        }
        // A general Fabric storage view supports extraction only.
        return offered;
    }

    public ItemStack extractItem(int slot, int count, boolean simulate) {
        var view = slots.get(slot);
        if (view.isResourceBlank()) {
            return ItemStack.EMPTY;
        }
        var item = view.getResource();
        long moved = FabricTransfers.perform(count, simulate, tx -> view.extract(item, count, tx));
        return moved == 0 ? ItemStack.EMPTY : item.toStack(Math.toIntExact(moved));
    }
}

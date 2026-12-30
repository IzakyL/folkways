package io.github.izakyl.folkways.core.shell.create.dispatch;

import com.simibubi.create.content.logistics.box.PackageItem;
import io.github.fabricators_of_create.porting_lib.transfer.item.ItemStackHandler;
import io.github.izakyl.folkways.core.facility.internal.StorageSlots;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

record ParcelInventory(StorageSlots handler) implements ShelfInventory {
    ParcelInventory(Storage<ItemVariant> storage) {
        this(new StorageSlots(storage));
    }

    @Override
    public int getContainerSize() {
        return handler.getSlots();
    }

    @Override
    public ItemStack getItem(int slot) {
        return handler.getStackInSlot(slot);
    }

    @Override
    public ItemStack extractItem(int slot, int count, boolean simulate) {
        return handler.extractItem(slot, count, simulate);
    }

    static boolean hasOrderData(ItemStack parcel) {
        return parcel.hasTag() && parcel.getTag().contains("Fragment", Tag.TAG_COMPOUND);
    }

    static int slots(ItemStackHandler handler) {
        return handler.getSlotCount();
    }

    static ItemStackHandler empty() {
        return new ItemStackHandler(PackageItem.SLOTS);
    }

    static ItemStack insert(Storage<ItemVariant> target, ItemStack stack, boolean simulate) {
        return StorageSlots.insert(target, stack, simulate);
    }

    static ItemStack pack(ItemStackHandler contents, ItemStack stack) {
        return insert(contents, stack, false);
    }
}

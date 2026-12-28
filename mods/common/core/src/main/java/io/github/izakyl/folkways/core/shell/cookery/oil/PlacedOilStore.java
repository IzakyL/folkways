package io.github.izakyl.folkways.core.shell.cookery.oil;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.decoration.OilPotBlockEntity;
import io.github.izakyl.folkways.core.item.api.Containers;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** A view of the one actual native 256-oil slot, with no copied inventory or extra logical slots. */
public final class PlacedOilStore implements Container {
    private static boolean registered;
    private final OilPotBlockEntity pot;
    private final OilSlot nativeSlot;

    private PlacedOilStore(OilPotBlockEntity pot, OilSlot nativeSlot) {
        this.pot = pot;
        this.nativeSlot = nativeSlot;
    }

    public static synchronized void register() {
        if (!registered) {
            Containers.register(OilPotBlockEntity.class, (level, pot) ->
                OilSlot.of(pot).map(slot -> new PlacedOilStore(pot, slot)));
            registered = true;
        }
    }

    public int getContainerSize() { return nativeSlot.handler().getSlots(); }
    public boolean isEmpty() { return nativeSlot.handler().getStackInSlot(0).isEmpty(); }
    public int getMaxStackSize() { return nativeSlot.handler().getSlotLimit(0); }
    public int getMaxStackSize(ItemStack stack) { return canPlaceItem(0, stack) ? getMaxStackSize() : 0; }
    public ItemStack getItem(int slot) { return nativeSlot.handler().getStackInSlot(slot); }
    public ItemStack removeItem(int slot, int amount) { return nativeSlot.handler().extractItem(slot, amount, false); }
    public ItemStack removeItemNoUpdate(int slot) { return nativeSlot.handler().extractItem(slot, Integer.MAX_VALUE, false); }

    public void setItem(int slot, ItemStack stack) {
        if (!stack.isEmpty() && (!canPlaceItem(slot, stack) || stack.getCount() > nativeSlot.handler().getSlotLimit(slot))) {
            throw new IllegalArgumentException("the native oil pot rejects this stack");
        }
        nativeSlot.handler().setStackInSlot(slot, stack);
    }

    public boolean canPlaceItem(int slot, ItemStack stack) { return nativeSlot.handler().isItemValid(slot, stack); }

    public void setChanged() {
        // A caller may have changed the live stack reference. Resubmit it so the native count, model and save agree.
        nativeSlot.handler().setStackInSlot(0, nativeSlot.handler().getStackInSlot(0));
        pot.setChanged();
    }

    public boolean stillValid(Player player) { return Container.stillValidBlockEntity(pot, player); }
    public void clearContent() { nativeSlot.handler().setStackInSlot(0, ItemStack.EMPTY); }
}

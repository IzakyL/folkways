package io.github.izakyl.folkways.core.shell.storage;

import io.github.izakyl.folkways.core.base.NativeHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

public final class ItemHandlers {
    private ItemHandlers() {
    }

    public static IItemHandler slots(IItemHandler storage) {
        return storage;
    }

    public static IItemHandler at(ServerLevel level, BlockPos target, Direction side) {
        return NativeHandlers.items(level, target, side);
    }

    public static CellPort.Cell cell(IItemHandlerModifiable handler, int slot, int multiplier) {
        return new CellPort.Cell() {
            @Override
            public ItemStack prototype() {
                return handler.getStackInSlot(slot).copyWithCount(1);
            }

            @Override
            public int count() {
                return handler.getStackInSlot(slot).getCount();
            }

            @Override
            public int limit(ItemStack stack) {
                return Math.min(handler.getSlotLimit(slot), stack.getMaxStackSize() * multiplier);
            }

            @Override
            public boolean accepts(ItemStack stack) {
                return handler.isItemValid(slot, stack);
            }

            @Override
            public void write(ItemStack prototype, int count) {
                handler.setStackInSlot(slot, prototype.copyWithCount(count));
            }
        };
    }
}

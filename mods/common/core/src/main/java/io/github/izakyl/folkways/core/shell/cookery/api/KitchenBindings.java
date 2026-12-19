package io.github.izakyl.folkways.core.shell.cookery.api;

import com.github.ysbbbbbb.kaleidoscopecookery.block.food.FoodBiteBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.block.food.FoodBiteOneByTwoBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.block.food.FoodBiteThreeByThreeBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.KitchenwareRacksBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import io.github.izakyl.folkways.core.base.StackIdentity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class KitchenBindings {
    private KitchenBindings() {
    }

    static boolean appliance(BlockState state) {
        return state.is(ModBlocks.CHOPPING_BOARD.get()) || state.is(ModBlocks.STOCKPOT.get())
            || state.is(ModBlocks.POT.get()) || state.is(ModBlocks.BAMBOO_TRAY.get())
            || state.is(ModBlocks.TEAPOT.get()) || state.is(ModBlocks.STOVE.get())
            || state.is(ModBlocks.SHAWARMA_SPIT.get()) || state.is(ModBlocks.STEAMER.get())
            || state.is(ModBlocks.MILLSTONE.get());
    }

    static boolean teapot(BlockState state) {
        return state.is(ModBlocks.TEAPOT.get());
    }

    static boolean handlesAcross(BlockState state) {
        return state.is(ModBlocks.STOCKPOT.get()) || state.is(ModBlocks.STEAMER.get());
    }

    static boolean rack(BlockState state) {
        return state.is(ModBlocks.KITCHENWARE_RACKS.get());
    }

    static boolean stove(BlockState state) {
        return state.is(ModBlocks.STOVE.get());
    }

    public static boolean singleDish(Block block) {
        return block instanceof FoodBiteBlock && !(block instanceof FoodBiteOneByTwoBlock)
            && !(block instanceof FoodBiteThreeByThreeBlock);
    }

    public static boolean food(ItemStack stack) {
        return stack.getFoodProperties(null) != null;
    }

    public static void write(KitchenwareRacksBlockEntity rack, int slot, ItemStack stack) {
        if (slot == 0) {
            rack.setItemLeft(stack);
        } else {
            rack.setItemRight(stack);
        }
    }

    static ItemStack deposit(ServerLevel level, BlockPos pos, ItemStack offered, boolean simulate) {
        var handler = KitchenHardware.handler(level, pos);
        if (handler == null) {
            return ItemStack.EMPTY;
        }
        ItemStack rest = offered.copy();
        for (int slot = 0; slot < handler.getSlots() && !rest.isEmpty(); slot++) {
            rest = handler.insertItem(slot, rest, simulate);
        }
        return offered.copyWithCount(offered.getCount() - rest.getCount());
    }

    static ItemStack draw(ServerLevel level, BlockPos pos, ItemStack wanted, boolean simulate) {
        var handler = KitchenHardware.handler(level, pos);
        if (handler == null) {
            return ItemStack.EMPTY;
        }
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            if (StackIdentity.same(handler.getStackInSlot(slot), wanted)) {
                return handler.extractItem(slot, wanted.getCount(), simulate);
            }
        }
        return ItemStack.EMPTY;
    }
}

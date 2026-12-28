package io.github.izakyl.folkways.core.shell.cookery.api;

import com.github.ysbbbbbb.kaleidoscopecookery.block.food.FoodBiteBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.KitchenwareRacksBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.facility.api.control.Port;
import io.github.izakyl.folkways.core.item.api.ItemStacks;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Fabric Cookery 1.0.1 exposes blocks directly and stores a single result on the board. */
public final class KitchenBindings {
    public interface Board {
        ItemStack folkways$currentCutStack();
    }

    private KitchenBindings() {
    }

    public static TagKey<Item> tools() {
        // Fabric Cookery registers its spatula and knives outside the common tools tag on 1.20.1.
        return TagKey.create(Registries.ITEM, PlatformIds.of("folkways_core", "cookery_rack_tools"));
    }

    static void wear(ServerLevel level, LivingEntity user, ItemStack ignition) {
        ItemStacks.hurtAndBreak(ignition, 1, level, user, ignored -> {});
    }

    public static boolean food(ItemStack stack) {
        return KitchenHardware.food(stack);
    }

    static boolean appliance(BlockState state) {
        return state.is(ModBlocks.CHOPPING_BOARD) || state.is(ModBlocks.STOCKPOT)
            || state.is(ModBlocks.POT) || stove(state) || state.is(ModBlocks.SHAWARMA_SPIT);
    }

    static boolean teapot(BlockState state) {
        // The Fabric release has no teapot.
        return false;
    }

    static boolean handlesAcross(BlockState state) {
        return state.is(ModBlocks.STOCKPOT);
    }

    static boolean rack(BlockState state) {
        return state.is(ModBlocks.KITCHENWARE_RACKS);
    }

    static boolean stove(BlockState state) {
        return state.is(ModBlocks.STOVE);
    }

    public static boolean singleDish(Block block) {
        return block instanceof FoodBiteBlock;
    }

    public interface RackSlots {
        void folkways$setLeft(ItemStack stack);
        void folkways$setRight(ItemStack stack);
    }

    public static void write(KitchenwareRacksBlockEntity rack, int slot, ItemStack stack) {
        var slots = (RackSlots) rack;
        if (slot == 0) {
            slots.folkways$setLeft(stack);
        } else {
            slots.folkways$setRight(stack);
        }
    }

    static ItemStack deposit(ServerLevel level, BlockPos pos, ItemStack offered, boolean simulate) {
        return transfer(level, pos, Port.Operation.PUT, offered, simulate);
    }

    static ItemStack draw(ServerLevel level, BlockPos pos, ItemStack wanted, boolean simulate) {
        return transfer(level, pos, Port.Operation.TAKE, wanted, simulate);
    }

    private static ItemStack transfer(ServerLevel level, BlockPos pos, Port.Operation operation,
                                      ItemStack stack, boolean simulate) {
        var storage = ItemStorage.SIDED.find(level, pos, null);
        if (storage == null || Transaction.isOpen()) {
            return ItemStack.EMPTY;
        }
        var variant = ItemVariant.of(stack);
        try (var transaction = Transaction.openOuter()) {
            long moved = switch (operation) {
                case PUT -> storage.insert(variant, stack.getCount(), transaction);
                case TAKE -> storage.extract(variant, stack.getCount(), transaction);
            };
            if (moved < 0 || moved > stack.getCount()) {
                throw new IllegalStateException("Invalid appliance transfer amount: " + moved);
            }
            if (!simulate && moved > 0) {
                transaction.commit();
            }
            return stack.copyWithCount(Math.toIntExact(moved));
        }
    }
}

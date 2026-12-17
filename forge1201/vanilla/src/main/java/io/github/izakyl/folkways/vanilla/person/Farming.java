package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.farming.FarmingTrade;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraftforge.event.ForgeEventFactory;

final class Farming {
    private Farming() {
    }

    @Nullable
    static Runnable work(ServerLevel level, BlockPos soil, ResidentEntity worker, Supplies supplies) {
        if (!ForgeEventFactory.getMobGriefingEvent(level, worker)) {
            return null;
        }
        BlockPos pos = soil.above();
        var ground = level.getBlockState(soil);
        var state = level.getBlockState(pos);
        if (state.isAir() && (ground.is(Blocks.DIRT) || ground.is(Blocks.GRASS_BLOCK))) {
            var hoe = supplies.first(stack -> stack.getItem() instanceof HoeItem);
            if (hoe != null) {
                return () -> {
                    if (level.setBlockAndUpdate(soil, Blocks.FARMLAND.defaultBlockState())) {
                        hoe.stack().hurtAndBreak(1, worker, entity -> entity.broadcastBreakEvent(InteractionHand.MAIN_HAND));
                        hoe.store().setChanged();
                    }
                };
            }
        }
        if (!ground.is(Blocks.FARMLAND)) {
            return null;
        }
        if (state.isAir()) {
            var seed = supplies.first(stack -> stack.getItem() instanceof BlockItem item
                && item.getBlock() instanceof CropBlock crop && crop.defaultBlockState().canSurvive(level, pos));
            if (seed != null) {
                var plant = ((BlockItem) seed.stack().getItem()).getBlock().defaultBlockState();
                return () -> {
                    if (level.setBlockAndUpdate(pos, plant)) {
                        seed.take();
                    }
                };
            }
        }
        if (!(state.getBlock() instanceof CropBlock crop)) {
            return null;
        }
        if (!crop.isMaxAge(state)) {
            var meal = supplies.first(stack -> stack.is(Items.BONE_MEAL));
            if (meal != null && crop.isValidBonemealTarget(level, pos, state, false)) {
                return () -> {
                    if (BoneMealItem.growCrop(meal.stack(), level, pos)) {
                        meal.store().setChanged();
                        level.levelEvent(1505, pos, 0);
                    }
                };
            }
            return null;
        }
        return () -> {
            var drops = Block.getDrops(state, level, pos, level.getBlockEntity(pos), worker, ItemStack.EMPTY);
            var seed = crop.getCloneItemStack(level, pos, state);
            var replant = drops.stream().filter(stack -> ItemStack.isSameItemSameTags(seed, stack)).findFirst();
            var next = replant.isPresent() ? crop.getStateForAge(0) : Blocks.AIR.defaultBlockState();
            if (!level.setBlockAndUpdate(pos, next)) {
                return;
            }
            if (level.random.nextDouble() >= worker.effects().value(FarmingTrade.SEED_SAVING)) {
                replant.ifPresent(stack -> stack.shrink(1));
            }
            double bonus = worker.effects().value(FarmingTrade.HARVEST_BONUS);
            for (ItemStack drop : drops) {
                if (!drop.isEmpty() && (!drop.is(seed.getItem()) || drop.isEdible())) {
                    double extra = bonus * drop.getCount();
                    drop.grow((int) extra + (level.random.nextDouble() < extra % 1 ? 1 : 0));
                }
                if (!drop.isEmpty() && worker.getMainHandItem().isEmpty()) {
                    worker.setItemInHand(InteractionHand.MAIN_HAND, drop);
                } else {
                    supplies.returnItem(level, pos, drop);
                }
            }
        };
    }
}

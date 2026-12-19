package io.github.izakyl.folkways.vanilla.farming;

import io.github.izakyl.folkways.core.work.api.DigTools;
import io.github.izakyl.folkways.core.work.api.ToolNeed;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

public final class FarmPlatform {
    public static final ToolNeed AXE = DigTools.axe();
    public static final ToolNeed HOE = new ToolNeed.Ability(ItemAbilities.HOE_TILL);
    public static final ToolNeed SHEARS = new ToolNeed.Ability(ItemAbilities.SHEARS_HARVEST);

    private FarmPlatform() {
    }

    static boolean canGrow(BonemealableBlock plant, LevelReader level, BlockPos at, BlockState state) {
        return plant.isValidBonemealTarget(level, at, state);
    }

    static boolean edible(ItemStack stack) {
        return stack.has(net.minecraft.core.component.DataComponents.FOOD);
    }

    public static float compostChance(ItemStack stack) {
        return ComposterBlock.getValue(stack);
    }

    public static boolean canTill(ItemStack hoe) {
        return hoe.canPerformAction(ItemAbilities.HOE_TILL);
    }

    static BlockState tilled(BlockState state, UseOnContext context) {
        return state.getToolModifiedState(context, ItemAbilities.HOE_TILL, true);
    }

    static boolean fertilize(ItemStack meal, ServerLevel level, BlockPos at) {
        return BoneMealItem.applyBonemeal(meal, level, at, FakePlayerFactory.getMinecraft(level));
    }
}

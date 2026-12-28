package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;
import net.minecraftforge.common.ForgeHooks;

final class Cooking {
    private Cooking() {
    }

    @Nullable
    static Runnable work(ServerLevel level, ResidentEntity worker, Supplies supplies, ItemStack target,
            AbstractFurnaceBlockEntity furnace) {
        var result = furnace.getItem(2);
        if (!result.isEmpty()) {
            if (!ItemStack.isSameItemSameTags(result, target)) {
                return null;
            }
            return () -> {
                worker.setItemInHand(InteractionHand.MAIN_HAND, furnace.removeItem(2, result.getCount()));
                furnace.setChanged();
            };
        }
        RecipeType<? extends AbstractCookingRecipe> type = furnace instanceof BlastFurnaceBlockEntity
            ? RecipeType.BLASTING : furnace instanceof SmokerBlockEntity ? RecipeType.SMOKING : RecipeType.SMELTING;
        var input = furnace.getItem(0);
        var raw = input.isEmpty() ? supplies.first(stack -> cooks(level, type, stack, target)) : null;
        if (input.isEmpty() ? raw == null : !cooks(level, type, input, target)) {
            return null;
        }
        var fuel = furnace.getItem(1);
        boolean cold = !furnace.getBlockState().getValue(AbstractFurnaceBlock.LIT);
        if (cold && fuel.is(Items.BUCKET)) {
            return () -> {
                worker.setItemInHand(InteractionHand.MAIN_HAND, furnace.removeItem(1, fuel.getCount()));
                furnace.setChanged();
            };
        }
        boolean needsFuel = cold && fuel.isEmpty();
        var burn = needsFuel ? supplies.first(stack ->
            (raw == null || raw.stack() != stack || stack.getCount() > 1)
                && ForgeHooks.getBurnTime(stack, type) > 0) : null;
        if ((needsFuel && burn == null) || (burn == null && raw == null)) {
            return null;
        }
        return () -> {
            if (raw != null) {
                furnace.setItem(0, raw.take());
            }
            if (burn != null) {
                furnace.setItem(1, burn.take());
            }
            furnace.setChanged();
        };
    }

    private static boolean cooks(ServerLevel level, RecipeType<? extends AbstractCookingRecipe> type,
            ItemStack stack, ItemStack target) {
        var input = new SimpleContainer(stack.copyWithCount(1));
        return level.getRecipeManager().getRecipeFor(type, input, level)
            .filter(recipe -> !FolkwaysVanillaConfig.refusedRecipes().contains(recipe.getId()))
            .filter(recipe -> ItemStack.isSameItemSameTags(recipe.assemble(input, level.registryAccess()), target))
            .isPresent();
    }
}

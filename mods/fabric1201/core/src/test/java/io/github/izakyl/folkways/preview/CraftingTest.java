package io.github.izakyl.folkways.preview;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

public final class CraftingTest {
    @BeforeClass
    public static void loadItems() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void shapedSlotsKeepHolesAndUseOnlyOneCopy() {
        var ingredients = NonNullList.of(Ingredient.EMPTY, Ingredient.of(Items.IRON_INGOT), Ingredient.EMPTY,
            Ingredient.EMPTY, Ingredient.of(Items.IRON_INGOT));
        var shears = new ShapedRecipe(new ResourceLocation("test:shears"), "", CraftingBookCategory.MISC,
            2, 2, ingredients, new ItemStack(Items.SHEARS));
        var iron = new ItemStack(Items.IRON_INGOT, 4);
        var grid = Crafting.grid(shears, List.of(iron, iron)).orElseThrow();
        assertTrue(shears.matches(grid, null));
        assertEquals(1, grid.getItem(0).getCount());
        assertEquals(1, grid.getItem(4).getCount());
        grid.getItem(0).shrink(1);
        assertEquals(4, iron.getCount());
        assertTrue(Crafting.grid(shears, List.of(iron)).isEmpty());
        assertTrue(Crafting.grid(shears, List.of(iron, iron, iron)).isEmpty());
    }

    @Test
    public void shapelessInputsFollowTheWorkersIngredientOrder() {
        var ingredients = NonNullList.of(Ingredient.EMPTY, Ingredient.of(Items.FLINT), Ingredient.of(Items.IRON_INGOT));
        var lighter = new ShapelessRecipe(new ResourceLocation("test:lighter"), "", CraftingBookCategory.MISC,
            new ItemStack(Items.FLINT_AND_STEEL), ingredients);
        var flint = new ItemStack(Items.FLINT);
        var iron = new ItemStack(Items.IRON_INGOT);
        assertTrue(Crafting.grid(lighter, List.of(flint, iron)).isPresent());
        assertTrue(Crafting.grid(lighter, List.of(iron, flint)).isEmpty());
    }
}

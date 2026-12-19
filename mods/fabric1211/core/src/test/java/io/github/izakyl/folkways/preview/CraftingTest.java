package io.github.izakyl.folkways.preview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.junit.BeforeClass;
import org.junit.Test;

public class CraftingTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void restoresSpacesAndDoesNotConsumeInputStacks() {
        var pattern = ShapedRecipePattern.of(Map.of('p', Ingredient.of(Items.OAK_PLANKS)), "p p", "ppp");
        var recipe = new ShapedRecipe("", CraftingBookCategory.MISC, pattern, new ItemStack(Items.OAK_BOAT));
        var planks = new ItemStack(Items.OAK_PLANKS, 15);
        var inputs = List.of(planks, planks, planks, planks, planks);
        var input = Crafting.grid(recipe, inputs);
        assertEquals(5, Crafting.requirements(recipe).size());
        assertTrue(input.getItem(1, 0).isEmpty());
        assertTrue(recipe.matches(input, null));
        assertTrue(recipe.assemble(input, RegistryAccess.EMPTY).is(Items.OAK_BOAT));
        input.getItem(0).shrink(1);
        assertEquals(15, planks.getCount());
        assertTrue(Crafting.grid(recipe, inputs.subList(1, 5)).isEmpty());
    }

    @Test
    public void rejectsBucketRemainders() {
        var recipe = new ShapelessRecipe("", CraftingBookCategory.MISC, new ItemStack(Items.CAKE),
            NonNullList.of(Ingredient.EMPTY, Ingredient.of(Items.MILK_BUCKET)));
        assertTrue(Crafting.requirements(recipe).isEmpty());
        assertTrue(Crafting.grid(recipe, List.of(new ItemStack(Items.MILK_BUCKET))).isEmpty());
    }

    @Test
    public void matchesOutputComponentsAndInvalidatesReloadedRecipes() {
        var output = new ItemStack(Items.STICK, 4);
        output.set(DataComponents.CUSTOM_NAME, Component.literal("Carved"));
        var recipe = new ShapelessRecipe("", CraftingBookCategory.MISC, output,
            NonNullList.of(Ingredient.EMPTY, Ingredient.of(Items.OAK_PLANKS)));
        var manager = new RecipeManager(RegistryAccess.EMPTY);
        manager.replaceRecipes(List.of(new RecipeHolder<>(ResourceLocation.withDefaultNamespace("carved"), recipe)));
        assertTrue(Crafting.candidates(manager, RegistryAccess.EMPTY, new ItemStack(Items.STICK)).isEmpty());
        var request = output.copyWithCount(1);
        assertEquals(List.of(recipe), Crafting.candidates(manager, RegistryAccess.EMPTY, request));
        manager.replaceRecipes(List.of());
        assertTrue(Crafting.candidates(manager, RegistryAccess.EMPTY, request).isEmpty());
    }
}

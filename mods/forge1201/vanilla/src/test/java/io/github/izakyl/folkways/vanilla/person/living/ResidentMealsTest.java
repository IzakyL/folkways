package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.base.persist.Reader;
import net.minecraft.world.Difficulty;
import net.minecraft.world.food.FoodProperties;
import org.junit.Test;

import static org.junit.Assert.*;

public class ResidentMealsTest {
    @Test
    public void convertsSaturationModifierToFoodPointsAndPersistsThem() {
        Hunger hunger = new Hunger();
        hunger.addExhaustion(61, Difficulty.NORMAL);
        assertEquals(10, hunger.foodLevel());
        assertEquals(0, hunger.saturation(), 0);

        FoodProperties food = new FoodProperties.Builder().nutrition(5).saturationMod(0.6F).build();
        assertTrue(hunger.canEatMeal(food));
        hunger.eat(food);
        Hunger restored = new Hunger();
        restored.load(Reader.of(hunger.save()));
        assertEquals(15, restored.foodLevel());
        assertEquals(6, restored.saturation(), 0);
        assertEquals(1, restored.exhaustion(), 0);
    }
}

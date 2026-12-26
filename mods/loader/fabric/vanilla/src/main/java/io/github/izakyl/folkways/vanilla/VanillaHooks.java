package io.github.izakyl.folkways.vanilla;

import net.fabricmc.fabric.api.registry.FuelRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;

public final class VanillaHooks {
    private VanillaHooks() {
    }

    public static FoodProperties food(ItemStack stack, LivingEntity eater) {
        return VanillaItems.food(stack);
    }

    public static ItemStack remainder(ItemStack stack) {
        var item = stack.getItem().getCraftingRemainingItem();
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    public static int burnTime(ServerLevel level, Container furnace, ItemStack stack, RecipeType<?> type) {
        Integer ticks = FuelRegistry.INSTANCE.get(stack.getItem());
        return ticks == null ? 0 : ticks;
    }

    public static boolean seated(Entity passenger) {
        return passenger.isPassenger() && passenger.getVehicle() != null;
    }

    public static boolean canDrown(Mob body) {
        return body.isUnderWater() && !body.canBreatheUnderwater();
    }
}

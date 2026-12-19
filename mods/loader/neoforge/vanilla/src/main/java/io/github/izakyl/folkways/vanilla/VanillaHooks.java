package io.github.izakyl.folkways.vanilla;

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
        return stack.getFoodProperties(eater);
    }

    public static ItemStack remainder(ItemStack stack) {
        return stack.getCraftingRemainingItem();
    }

    public static int burnTime(ServerLevel level, Container furnace, ItemStack stack, RecipeType<?> type) {
        return stack.getBurnTime(type);
    }

    public static boolean seated(Entity passenger) {
        return passenger.isPassenger() && passenger.getVehicle() != null && passenger.getVehicle().shouldRiderSit();
    }

    public static boolean canDrown(Mob body) {
        var fluid = body.getEyeInFluidType();
        return !fluid.isAir() && body.canDrownInFluidType(fluid);
    }
}

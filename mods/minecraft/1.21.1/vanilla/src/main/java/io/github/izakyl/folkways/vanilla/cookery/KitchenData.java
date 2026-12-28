package io.github.izakyl.folkways.vanilla.cookery;

import io.github.izakyl.folkways.core.work.api.Worker;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class KitchenData {
    private KitchenData() {
    }

    static void applyEffects(ServerLevel level, Worker who, FoodProperties food) {
        for (var effect : food.effects()) {
            if (level.random.nextFloat() < effect.probability()) {
                who.body().addEffect(new MobEffectInstance(effect.effect()));
            }
        }
    }

    public static CompoundTag contents(ServerLevel level, BlockEntity pot) {
        return pot.saveCustomOnly(level.registryAccess());
    }

    public static Ingredient carrier(Tag tag) {
        return Ingredient.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
    }

    public static CompoundTag saveItems(ServerLevel level, NonNullList<ItemStack> items) {
        return ContainerHelper.saveAllItems(new CompoundTag(), items, level.registryAccess());
    }

    public static void loadItems(ServerLevel level, CompoundTag tag, NonNullList<ItemStack> items) {
        ContainerHelper.loadAllItems(tag, items, level.registryAccess());
    }

    @SuppressWarnings("unchecked")
    public static <R extends Recipe<?>> Tag snapshot(ServerLevel level, R recipe) {
        return ((RecipeSerializer<R>) recipe.getSerializer()).codec().codec()
            .encodeStart(RegistryOps.create(NbtOps.INSTANCE, level.registryAccess()), recipe).getOrThrow();
    }

    public static Tag saveLid(ServerLevel level, ItemStack lid) {
        return lid.saveOptional(level.registryAccess());
    }
}

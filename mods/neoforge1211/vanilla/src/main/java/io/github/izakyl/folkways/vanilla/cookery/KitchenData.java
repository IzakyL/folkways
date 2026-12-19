package io.github.izakyl.folkways.vanilla.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.FlexPotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.FlexStockpotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.PotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.StockpotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.serializer.FlexPotRecipeSerializer;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.serializer.FlexStockpotRecipeSerializer;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.serializer.PotRecipeSerializer;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.serializer.StockpotRecipeSerializer;
import io.github.izakyl.folkways.core.work.api.Worker;
import java.util.List;
import java.util.Optional;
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
import net.minecraft.world.level.block.entity.BlockEntity;

public final class KitchenData {
    private KitchenData() {
    }

    static FoodProperties serving(FoodProperties nativeBite, double ratio) {
        List<FoodProperties.PossibleEffect> effects = nativeBite.effects().stream()
            .map(effect -> new FoodProperties.PossibleEffect(() -> new MobEffectInstance(effect.effect().getEffect(),
                (int) Math.round(effect.effect().getDuration() * ratio), effect.effect().getAmplifier()),
                effect.probability())).toList();
        return new FoodProperties((int) Math.round(nativeBite.nutrition() * ratio),
            (float) (nativeBite.saturation() * ratio), nativeBite.canAlwaysEat(), nativeBite.eatSeconds(),
            Optional.empty(), effects);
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

    public static Tag snapshot(ServerLevel level, PotRecipe recipe) {
        return PotRecipeSerializer.CODEC.codec()
            .encodeStart(RegistryOps.create(NbtOps.INSTANCE, level.registryAccess()), recipe).getOrThrow();
    }

    public static Tag snapshot(ServerLevel level, FlexPotRecipe recipe) {
        return FlexPotRecipeSerializer.CODEC.codec()
            .encodeStart(RegistryOps.create(NbtOps.INSTANCE, level.registryAccess()), recipe).getOrThrow();
    }

    public static Tag snapshot(ServerLevel level, StockpotRecipe recipe) {
        return StockpotRecipeSerializer.CODEC.codec()
            .encodeStart(RegistryOps.create(NbtOps.INSTANCE, level.registryAccess()), recipe).getOrThrow();
    }

    public static Tag snapshot(ServerLevel level, FlexStockpotRecipe recipe) {
        return FlexStockpotRecipeSerializer.CODEC.codec()
            .encodeStart(RegistryOps.create(NbtOps.INSTANCE, level.registryAccess()), recipe).getOrThrow();
    }

    public static Tag saveLid(ServerLevel level, ItemStack lid) {
        return lid.saveOptional(level.registryAccess());
    }
}

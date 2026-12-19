package io.github.izakyl.folkways.vanilla.cookery;

import com.google.gson.JsonParser;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.netty.buffer.Unpooled;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.entity.BlockEntity;

/** The recipe serializer is the canonical snapshot for 1.20.1, where recipes have no data codec. */
public final class KitchenData {
    private KitchenData() {
    }

    @SuppressWarnings("unchecked")
    public static <R extends Recipe<?>> ByteArrayTag snapshot(ServerLevel level, R recipe) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ((RecipeSerializer<R>) recipe.getSerializer()).toNetwork(buffer, recipe);
            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.readBytes(bytes);
            return new ByteArrayTag(bytes);
        } finally {
            buffer.release();
        }
    }

    static FoodProperties serving(FoodProperties nativeBite, double ratio) {
        var food = new FoodProperties.Builder()
            .nutrition((int) Math.round(nativeBite.getNutrition() * ratio))
            .saturationMod(nativeBite.getSaturationModifier());
        if (nativeBite.canAlwaysEat()) {
            food.alwaysEat();
        }
        if (nativeBite.isFastFood()) {
            food.fast();
        }
        for (var effect : nativeBite.getEffects()) {
            var instance = effect.getFirst();
            food.effect(() -> new net.minecraft.world.effect.MobEffectInstance(instance.getEffect(),
                (int) Math.round(instance.getDuration() * ratio), instance.getAmplifier()), effect.getSecond());
        }
        return food.build();
    }

    static void applyEffects(ServerLevel level, Worker who, FoodProperties food) {
        for (var effect : food.getEffects()) {
            if (level.random.nextFloat() < effect.getSecond()) {
                who.body().addEffect(new MobEffectInstance(effect.getFirst()));
            }
        }
    }

    public static CompoundTag contents(ServerLevel level, BlockEntity pot) {
        return pot.saveWithoutMetadata();
    }

    public static Ingredient carrier(Tag tag) {
        return Ingredient.fromJson(JsonParser.parseString(tag.getAsString()));
    }

    public static CompoundTag saveItems(ServerLevel level, NonNullList<ItemStack> items) {
        return ContainerHelper.saveAllItems(new CompoundTag(), items);
    }

    public static void loadItems(ServerLevel level, CompoundTag tag, NonNullList<ItemStack> items) {
        ContainerHelper.loadAllItems(tag, items);
    }

    public static Tag saveLid(ServerLevel level, ItemStack lid) {
        return lid.save(new CompoundTag());
    }
}

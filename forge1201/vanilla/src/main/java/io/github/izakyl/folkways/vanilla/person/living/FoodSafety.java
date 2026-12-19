package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.front.api.Settings;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;


final class FoodSafety {
    // Some foods hurt directly in finishUsingItem rather than declaring a status effect.
    private static final TagKey<Item> UNSAFE = TagKey.create(Registries.ITEM,
        new ResourceLocation("folkways_vanilla", "unsafe_food"));

    private FoodSafety() {
    }

    // Supply plans name item kinds; the actual stack is checked again in the pack and before consumption.
    static Optional<ItemSpec> allowed(Optional<ItemSpec> configured, boolean blacklist) {
        return allowed(configured, blacklist, true);
    }

    static Optional<ItemSpec> allowed(Optional<ItemSpec> configured, boolean blacklist, boolean rejectUnsafe) {
        List<ItemSpec> allowed = new ArrayList<>();
        for (Item item : blacklist ? BuiltInRegistries.ITEM : configured.map(Goods::members).orElse(Set.of())) {
            ItemStack stack = item.getDefaultInstance();
            FoodProperties food = stack.getFoodProperties(null);
            if (blacklist && configured.filter(spec -> Goods.matches(stack, spec)).isPresent()) {
                continue;
            }
            if (food != null && food.getNutrition() > 0 && (!rejectUnsafe || safe(stack, food))) {
                allowed.add(ItemSpec.of(item));
            }
        }
        return allowed.isEmpty() ? Optional.empty() : Optional.of(ItemSpec.anyOf(allowed));
    }

    static boolean matches(Settings settings, ItemStack stack) {
        boolean listed = settings.items(LivingContent.FOOD.key()).filter(spec -> Goods.matches(stack, spec)).isPresent();
        return settings.choice(LivingContent.FOOD_MODE.key()).equals(LivingContent.BLACKLIST) != listed;
    }

    static boolean usable(Settings settings, ItemStack stack, FoodProperties food) {
        return food != null && (!settings.flag(LivingContent.FOOD_SAFETY.key()) || safe(stack, food));
    }

    static boolean safe(ItemStack stack, FoodProperties food) {
        if (food == null || stack.is(UNSAFE)) {
            return false;
        }
        if (food.getEffects().stream().anyMatch(pair -> pair.getSecond() > 0.0F
                && pair.getFirst().getEffect().getCategory() == MobEffectCategory.HARMFUL)) {
            return false;
        }
        return StewEffects.safe(stack);

    }
}

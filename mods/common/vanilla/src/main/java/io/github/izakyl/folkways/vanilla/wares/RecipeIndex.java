package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;

final class RecipeIndex {
    record Entry<T extends Recipe<?>>(ResourceLocation id, T value) {
    }

    private final RecipeManager source;
    private final ServerLevel level;

    private final Map<RecipeType<?>, Map<Item, List<Entry<?>>>> byTypeAndOutput =
        new ConcurrentHashMap<>();

    private RecipeIndex(ServerLevel level, RecipeManager source) {
        this.level = level;
        this.source = source;
    }

    static RecipeIndex over(ServerLevel level, RecipeManager source) {
        return new RecipeIndex(level, source);
    }

    boolean reads(RecipeManager manager) {
        return source == manager;
    }

    @SuppressWarnings("unchecked")
    <T extends Recipe<?>> List<Entry<T>> select(RecipeType<T> type, ItemSpec goal,
            Function<RecipeManager, List<Entry<T>>> recipes) {
        Map<Item, List<Entry<?>>> byOutput =
            byTypeAndOutput.computeIfAbsent(type, ignored -> build(recipes.apply(source)));
        Set<Item> accepted = Goods.members(goal);
        if (accepted.size() == 1) {
            return (List<Entry<T>>) (List<?>)
                byOutput.getOrDefault(accepted.iterator().next(), List.of());
        }
        Set<Entry<?>> union = new LinkedHashSet<>();
        for (Item item : accepted) {
            union.addAll(byOutput.getOrDefault(item, List.of()));
        }
        List<Entry<?>> sorted = new ArrayList<>(union);
        sorted.sort(Comparator.comparing(holder -> holder.id().toString()));
        return (List<Entry<T>>) (List<?>) List.copyOf(sorted);
    }

    ItemStack resultOf(Recipe<?> recipe) {
        return recipe.getResultItem(level.registryAccess());
    }

    private <T extends Recipe<?>> Map<Item, List<Entry<?>>> build(List<Entry<T>> recipes) {
        Map<Item, List<Entry<?>>> byOutput = new HashMap<>();
        Set<ResourceLocation> refused = FolkwaysVanillaConfig.refusedRecipes();
        for (Entry<T> holder : recipes) {
            ItemStack result = holder.value().getResultItem(level.registryAccess());
            if (result.isEmpty() || refused.contains(holder.id())) {
                continue;
            }
            byOutput.computeIfAbsent(result.getItem(), ignored -> new ArrayList<>()).add(holder);
        }
        Map<Item, List<Entry<?>>> frozen = new HashMap<>();
        for (Map.Entry<Item, List<Entry<?>>> entry : byOutput.entrySet()) {
            List<Entry<?>> sorted = new ArrayList<>(entry.getValue());
            sorted.sort(Comparator.comparing(holder -> holder.id().toString()));
            frozen.put(entry.getKey(), List.copyOf(sorted));
        }
        return frozen;
    }
}

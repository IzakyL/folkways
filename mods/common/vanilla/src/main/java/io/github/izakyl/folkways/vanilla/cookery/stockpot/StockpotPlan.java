package io.github.izakyl.folkways.vanilla.cookery.stockpot;

import com.github.ysbbbbbb.kaleidoscopecookery.api.recipe.soupbase.ISoupBase;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.StockpotBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.StockpotRecipe;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.soupbase.FluidSoupBase;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.soupbase.MobSoupBase;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.soupbase.SoupBaseManager;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.IngredientSpecs;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.RecipeEntries;
import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.support.Leaves;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.vanilla.cookery.CookeryRecipes;
import io.github.izakyl.folkways.vanilla.cookery.KitchenRecipes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;

record StockpotPlan(ResourceLocation id, StockpotRecipe recipe, Tag definition, ItemStack result,
                    int portions, Need soup, List<Need> ingredients, Optional<Need> carrier, boolean flexible) {

    StockpotPlan {
        definition = definition.copy();
        result = result.copy();
        ingredients = List.copyOf(ingredients);
    }

    static Optional<KitchenRecipes.Entry<Recipe<?>>> find(ServerLevel level, ResourceLocation id) {
        return KitchenRecipes.find(level, id).filter(holder ->
            CookeryRecipes.isStockpot(holder.value()));
    }

    static Optional<StockpotPlan> of(ServerLevel level, KitchenRecipes.Entry<?> holder) {
        if (FolkwaysVanillaConfig.refusedRecipes().contains(holder.id())) {
            return Optional.empty();
        }
        var nativeRecipe = CookeryRecipes.stockpot(level, holder);
        if (nativeRecipe.isEmpty()) return Optional.empty();
        var recipe = nativeRecipe.get().recipe();
        var definition = nativeRecipe.get().snapshot();
        boolean flexible = nativeRecipe.get().flexible();
        ItemStack result = recipe.getResultItem(level.registryAccess());
        ISoupBase soup = SoupBaseManager.getSoupBase(recipe.soupBase());
        if (result.isEmpty() || soup == null) {
            return Optional.empty();
        }
        ItemStack display = soup.getDisplayStack();
        Optional<ItemSpec> soupItem =
            !display.isEmpty() && soup.isSoupBase(display)
            ? Optional.of(ItemSpec.of(display.getItem()))
            : Goods.accepting(soup::isSoupBase);
        if (soupItem.isEmpty()) {
            return Optional.empty();
        }
        List<Need> ingredients = new ArrayList<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            Optional<ItemSpec> item = specOf(ingredient);
            if (item.isEmpty()) {
                return Optional.empty();
            }
            ingredients.add(new Need(item.get(), 1));
        }
        if (ingredients.isEmpty()) {
            return Optional.empty();
        }
        int portions = Math.min(result.getCount(), StockpotBlockEntity.MAX_TAKEOUT_COUNT);
        Ingredient vessel = CookeryRecipes.carrier(recipe);
        Optional<ItemSpec> carrier = vessel.isEmpty() ? Optional.empty() : specOf(vessel);
        if (!vessel.isEmpty() && carrier.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new StockpotPlan(holder.id(), recipe, definition, result.copyWithCount(portions),
            portions, new Need(soupItem.get(), 1), merged(ingredients),
            carrier.map(item -> new Need(item, portions)), flexible));
    }

    boolean selected(ServerLevel level, StockpotBlockEntity pot) {
        return selected(level, KitchenRecipes.Soup.of(pot));
    }

    boolean selected(ServerLevel level, KitchenRecipes.Soup soup) {
        var input = soup.input();
        var fixed = level.getRecipeManager().getRecipeFor(ModRecipes.STOCKPOT_RECIPE, input, level);
        if (fixed.isPresent()) {
            return !flexible && RecipeEntries.id(fixed.get()).equals(id);
        }
        return flexible && CookeryRecipes.flexibleSoup(level, soup)
            .filter(id::equals).isPresent();
    }

    ItemStack expectedResult(ServerLevel level, List<ItemStack> inputs) {
        return CookeryRecipes.result(level, result, inputs, recipe.ingredients(), id, flexible);
    }
    ItemSpec produces() {
        return Goods.specOf(result);
    }

    List<Need> loadingNeeds(boolean hasLid, ItemSpec lid) {
        List<Need> needs = new ArrayList<>(ingredients);
        needs.add(soup);
        carrier.ifPresent(needs::add);
        if (!hasLid) {
            needs.add(new Need(lid, 1));
        }
        return merged(needs);
    }

    List<Amount> prepared() {
        return carrier.map(need -> List.of(new Amount(need.spec(), need.count()))).orElseGet(List::of);
    }

    List<Predicate<ItemStack>> loadingSlots(boolean hasLid, ItemSpec lid) {
        List<Predicate<ItemStack>> slots = new ArrayList<>();
        ISoupBase base = SoupBaseManager.getSoupBase(recipe.soupBase());
        slots.add(base == null ? stack -> false : base::isSoupBase);
        recipe.getIngredients().stream().filter(ingredient -> !ingredient.isEmpty()).forEach(slots::add);
        if (!hasLid) {
            slots.add(stack -> Goods.matches(stack, lid));
        }
        for (int serving = 0; serving < (carrier.isPresent() ? portions : 0); serving++) {
            slots.add(CookeryRecipes.carrier(recipe));
        }
        return List.copyOf(slots);
    }

    List<Need> perRunNeeds() {
        List<Need> needs = new ArrayList<>(ingredients);
        needs.add(soup);
        carrier.ifPresent(needs::add);
        return merged(needs).stream().map(need -> new Need(need.spec(), need.count(), true)).toList();
    }

    List<Need> totalNeeds(int runs, boolean hasLid, ItemSpec lid) {
        List<Need> needs = new ArrayList<>();
        perRunNeeds().forEach(need -> needs.add(new Need(need.spec(), need.count() * runs, true)));
        if (!hasLid) {
            needs.add(new Need(lid, 1, true));
        }
        return List.copyOf(needs);
    }

    List<Amount> workLeaves(int runs, boolean returnsLid) {
        List<Amount> leaves = new ArrayList<>(containers());
        leaves = leaves.stream().map(amount -> new Amount(amount.spec(), amount.count() * runs))
            .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        leaves.addAll(servingLeaves((long) portions * runs, returnsLid));
        return Leaves.merged(leaves);
    }

    List<Amount> loadingLeaves() {
        List<Amount> leaves = new ArrayList<>(containers());
        leaves.addAll(prepared());
        return Leaves.merged(leaves);
    }

    List<Amount> servingLeaves(long count, boolean returnsLid) {
        List<Amount> leaves = new ArrayList<>();
        if (result.getMaxStackSize() < Goods.stackSize(produces())) {
            // ItemSpec identifies goods by item; a recipe can lower an individual result stack's own limit.
            leaves.addAll(Leaves.room((int) ((count + result.getMaxStackSize() - 1) / result.getMaxStackSize())));
        } else {
            leaves.add(new Amount(produces(), count));
        }
        if (returnsLid) {
            leaves.add(new Amount(StockpotLoad.lid(), 1));
        }
        return List.copyOf(leaves);
    }

    private List<Amount> containers() {
        List<Amount> containers = new ArrayList<>();
        ISoupBase base = SoupBaseManager.getSoupBase(recipe.soupBase());
        if (base != null && (base.getClass() == FluidSoupBase.class || base.getClass() == MobSoupBase.class)) {
            containers.add(new Amount(Goods.specOf(Items.BUCKET.getDefaultInstance()), 1));
        } else {
            containers.addAll(Leaves.room(1));
        }
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            List<Item> alternatives = java.util.Arrays.stream(ingredient.getItems())
                .map(CookeryRecipes::container).filter(item -> item != Items.AIR).distinct().toList();
            if (alternatives.size() == 1) {
                containers.add(new Amount(Goods.specOf(alternatives.get(0).getDefaultInstance()), 1));
            } else if (alternatives.size() > 1 || KitchenRecipes.custom(ingredient)) {
                containers.addAll(Leaves.room(1));
            }
        }
        return Leaves.merged(containers);
    }
    private static Optional<ItemSpec> specOf(Ingredient ingredient) {
        return IngredientSpecs.of(ingredient);
    }

    private static List<Need> merged(List<Need> needs) {
        Map<ItemSpec, Long> count = new LinkedHashMap<>();
        needs.forEach(need -> count.merge(need.spec(), need.count(), Long::sum));
        // A narrow ingredient is drawn before an overlapping tag by the core as well as by the final matcher.
        return count.entrySet().stream().map(entry -> new Need(entry.getKey(), entry.getValue()))
            .sorted(Comparator.comparingInt(need -> Goods.members(need.spec()).size())).toList();
    }
}

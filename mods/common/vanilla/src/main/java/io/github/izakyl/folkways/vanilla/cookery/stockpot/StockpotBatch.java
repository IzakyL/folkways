package io.github.izakyl.folkways.vanilla.cookery.stockpot;

import com.github.ysbbbbbb.kaleidoscopecookery.api.blockentity.IStockpot;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.StockpotBlockEntity;
import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.world.api.BlockEntities;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import io.github.izakyl.folkways.vanilla.cookery.KitchenData;
import io.github.izakyl.folkways.vanilla.cookery.stockpot.mixin.StockpotTimer;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

// The pot owns its in-flight batch, rather than the resident or a plan which can disappear on a reload.
record StockpotBatch(UUID colony, UUID id, StockpotPlan plan, CompoundTag inputs,
                     ItemStack lid, boolean replaceLid) {

    static final String KEY = "folkways.cookery.stockpot";

    StockpotBatch {
        inputs = inputs.copy();
        lid = lid.copy();
    }

    static StockpotBatch start(UUID colony, UUID id, StockpotPlan plan, StockpotBlockEntity pot,
                               ServerLevel level, boolean replaceLid) {
        return new StockpotBatch(colony, id, plan, inputs(pot, level), pot.getLidItem(), replaceLid);
    }

    void save(StockpotBlockEntity pot, ServerLevel level) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("colony", colony);
        tag.putUUID("batch", id);
        tag.putString("recipe", plan.id().toString());
        tag.putBoolean("flexible", plan.flexible());
        tag.put("definition", plan.definition().copy());
        tag.put("inputs", inputs.copy());
        tag.put("lid", KitchenData.saveLid(level, lid));
        tag.putBoolean("replace_lid", replaceLid);
        PersistentTags.get(pot).put(KEY, tag);
        pot.setChanged();
    }

    static Readiness.NotYet cookingReadiness(StockpotBlockEntity pot, ServerLevel level) {
        if (pot.getStatus() == IStockpot.COOKING && pot.hasHeatSource(level)) {
            // The native pot finishes on the tick after the countdown reaches zero.
            return Readiness.notYet(1L + Math.max(0, ((StockpotTimer) pot).folkways$cookingTicks()));
        }
        return Readiness.notYet();
    }

    static boolean ours(StockpotBlockEntity pot, UUID colony) {
        CompoundTag tag = BlockEntities.data(pot).getCompound(KEY);
        return tag.hasUUID("colony") && colony.equals(tag.getUUID("colony"));
    }

    static boolean claimed(StockpotBlockEntity pot) {
        return BlockEntities.data(pot).contains(KEY, Tag.TAG_COMPOUND);
    }

    static Optional<StockpotBatch> load(StockpotBlockEntity pot, ServerLevel level, UUID colony) {
        if (!ours(pot, colony)) {
            return Optional.empty();
        }
        CompoundTag tag = BlockEntities.data(pot).getCompound(KEY);
        if (!tag.hasUUID("batch") || !tag.contains("definition") || !tag.contains("flexible", Tag.TAG_BYTE)
                || !tag.contains("inputs", Tag.TAG_COMPOUND) || !tag.contains("lid", Tag.TAG_COMPOUND)
                || !tag.contains("recipe", Tag.TAG_STRING) || !tag.contains("replace_lid", Tag.TAG_BYTE)) {
            return Optional.empty();
        }
        ResourceLocation recipe = ResourceLocation.tryParse(tag.getString("recipe"));
        if (recipe == null || !tag.hasUUID("batch") || !tag.contains("flexible", Tag.TAG_BYTE)
                || !tag.contains("replace_lid", Tag.TAG_BYTE) || !tag.contains("lid", Tag.TAG_COMPOUND)
                || !tag.contains("inputs", Tag.TAG_COMPOUND)) {
            return Optional.empty();
        }
        var holder = StockpotPlan.find(level, recipe).orElse(null);
        if (holder == null) {
            return Optional.empty();
        }
        return StockpotPlan.of(level, holder).filter(plan -> plan.definition().equals(tag.get("definition")) && plan.flexible() == tag.getBoolean("flexible"))
            .map(plan -> new StockpotBatch(colony, tag.getUUID("batch"), plan, tag.getCompound("inputs"),
                StackIdentity.readOptional(level.registryAccess(), tag.getCompound("lid")),
                tag.getBoolean("replace_lid")));
    }

    boolean valid(StockpotBlockEntity pot, ServerLevel level) {
        if (!ours(pot, colony) || !BlockEntities.data(pot).getCompound(KEY).hasUUID("batch")
                || !id.equals(BlockEntities.data(pot).getCompound(KEY).getUUID("batch"))
                || !plan.recipe().soupBase().equals(pot.getSoupBaseId()) || !pot.hasLid()
                || !StackIdentity.same(lid, pot.getLidItem())) {
            return false;
        }
        if (pot.getStatus() == IStockpot.PUT_INGREDIENT) {
            return matchesInputs(pot, level);
        }
        if (pot.getStatus() != IStockpot.COOKING && pot.getStatus() != IStockpot.FINISHED) {
            return false;
        }
        if (pot.getStatus() == IStockpot.COOKING && !matchesInputs(pot, level)) {
            return false;
        }
        CompoundTag current = KitchenData.contents(level, pot);
        return plan.id().toString().equals(current.getString("RecipeId"))
            && StackIdentity.same(result(level), pot.getResult())
            && pot.getTakeoutCount() == plan.portions();
    }

    ItemStack result(ServerLevel level) {
        NonNullList<ItemStack> saved = NonNullList.withSize(9, ItemStack.EMPTY);
        KitchenData.loadItems(level, inputs, saved);
        return plan.expectedResult(level, saved);
    }

    static void clear(StockpotBlockEntity pot) {
        PersistentTags.get(pot).remove(KEY);
        pot.setChanged();
    }

    private static CompoundTag inputs(StockpotBlockEntity pot, ServerLevel level) {
        return KitchenData.saveItems(level, pot.getInputs());
    }

    private boolean matchesInputs(StockpotBlockEntity pot, ServerLevel level) {
        NonNullList<ItemStack> saved = NonNullList.withSize(9, ItemStack.EMPTY);
        KitchenData.loadItems(level, inputs, saved);
        for (int slot = 0; slot < saved.size(); slot++) {
            if (!ItemStack.matches(saved.get(slot), pot.getInputs().get(slot))) {
                return false;
            }
        }
        return true;
    }
}

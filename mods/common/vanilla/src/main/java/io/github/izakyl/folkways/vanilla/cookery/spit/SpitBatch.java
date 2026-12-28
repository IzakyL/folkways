package io.github.izakyl.folkways.vanilla.cookery.spit;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.ShawarmaSpitBlockEntity;
import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.world.api.BlockEntities;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

final class SpitBatch {
    private static final String KEY = "folkways.cookery.spit";
    record Batch(UUID colony, UUID id, ResourceLocation recipe) { }
    private SpitBatch() { }
    static void remember(ShawarmaSpitBlockEntity spit, ServerLevel level, Batch batch) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("colony", batch.colony());
        tag.putUUID("batch", batch.id());
        tag.putString("recipe", batch.recipe().toString());
        tag.put("input", StackIdentity.saveOptional(level.registryAccess(), spit.cookingItem));
        tag.put("output", StackIdentity.saveOptional(level.registryAccess(), spit.cookedItem));
        PersistentTags.get(spit).put(KEY, tag);
        spit.setChanged();
    }

    static Optional<Batch> read(ShawarmaSpitBlockEntity spit, ServerLevel level) {
        CompoundTag tag = BlockEntities.data(spit).getCompound(KEY);
        if (!tag.hasUUID("batch") || !tag.hasUUID("colony") || !tag.contains("input", Tag.TAG_COMPOUND)
                || !tag.contains("output", Tag.TAG_COMPOUND) || !tag.contains("recipe", Tag.TAG_STRING)) {
            return Optional.empty();
        }
        ResourceLocation recipe = ResourceLocation.tryParse(tag.getString("recipe"));
        if (!tag.hasUUID("colony") || !tag.hasUUID("batch") || recipe == null || spit.cookedItem.isEmpty()
                || !tag.contains("input", Tag.TAG_COMPOUND) || !tag.contains("output", Tag.TAG_COMPOUND)) {
            return Optional.empty();
        }
        ItemStack input = StackIdentity.readOptional(level.registryAccess(), tag.getCompound("input"));
        ItemStack output = StackIdentity.readOptional(level.registryAccess(), tag.getCompound("output"));
        if (!ItemStack.matches(output, spit.cookedItem)
                || !(ItemStack.matches(input, spit.cookingItem) || spit.cookingItem.isEmpty() && spit.cookTime <= 0)) {
            return Optional.empty();
        }
        return Optional.of(new Batch(tag.getUUID("colony"), tag.getUUID("batch"), recipe));
    }

    static boolean ours(ShawarmaSpitBlockEntity spit, UUID colony) {
        CompoundTag tag = BlockEntities.data(spit).getCompound(KEY);
        return tag.hasUUID("colony") && tag.getUUID("colony").equals(colony);
    }

    static void clear(ShawarmaSpitBlockEntity spit) {
        PersistentTags.get(spit).remove(KEY);
        spit.setChanged();
    }
}

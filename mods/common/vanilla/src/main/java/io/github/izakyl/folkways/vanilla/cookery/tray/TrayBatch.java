package io.github.izakyl.folkways.vanilla.cookery.tray;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.BambooTrayBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.recipe.BambooTrayRecipe;
import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.world.api.BlockEntities;
import io.github.izakyl.folkways.core.world.api.BlockEntityData;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

final class TrayBatch {
    private static final String KEY = "folkways.cookery.tray";
    record Batch(UUID colony, UUID id, ResourceLocation recipe, int slot, BambooTrayRecipe.Subtype subtype, int time,
                 ItemStack input, ItemStack output) { }
    private TrayBatch() { }
    static void remember(BambooTrayBlockEntity tray, ServerLevel level, Batch batch) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("colony", batch.colony()); tag.putUUID("batch", batch.id());
        tag.putString("recipe", batch.recipe().toString()); tag.putInt("slot", batch.slot());
        tag.putString("subtype", batch.subtype().getSerializedName()); tag.putInt("time", batch.time());
        tag.put("input", StackIdentity.saveOptional(level.registryAccess(), batch.input()));
        tag.put("output", StackIdentity.saveOptional(level.registryAccess(), batch.output()));
        PersistentTags.get(tray).put(KEY, tag); tray.setChanged();
    }

    static Optional<Batch> read(BambooTrayBlockEntity tray, ServerLevel level) {
        CompoundTag tag = BlockEntities.data(tray).getCompound(KEY);
        if (!tag.hasUUID("batch") || !tag.hasUUID("colony") || !tag.contains("input", Tag.TAG_COMPOUND)
                || !tag.contains("output", Tag.TAG_COMPOUND) || !tag.contains("recipe", Tag.TAG_STRING)
                || !tag.contains("slot", Tag.TAG_INT) || !tag.contains("subtype", Tag.TAG_STRING)
                || !tag.contains("time", Tag.TAG_INT)) {
            return Optional.empty();
        }
        ResourceLocation recipe = ResourceLocation.tryParse(tag.getString("recipe"));
        int slot = tag.getInt("slot");
        if (!tag.hasUUID("colony") || !tag.hasUUID("batch") || recipe == null || slot < 0 || slot >= 4
                || !tag.contains("slot", Tag.TAG_INT) || !tag.contains("time", Tag.TAG_INT)) {
            return Optional.empty();
        }
        ItemStack input = StackIdentity.readOptional(level.registryAccess(), tag.getCompound("input"));
        ItemStack output = StackIdentity.readOptional(level.registryAccess(), tag.getCompound("output"));
        ItemStack actual = tray.getItem(slot);
        if (input.isEmpty() || output.isEmpty() || !(ItemStack.matches(input, actual) || ItemStack.matches(output, actual))) { return Optional.empty(); }
        String kind = tag.getString("subtype");
        if (!kind.equals("drying") && !kind.equals("wetting")) { return Optional.empty(); }
        return Optional.of(new Batch(tag.getUUID("colony"), tag.getUUID("batch"), recipe, slot,
            BambooTrayRecipe.Subtype.fromSerializedName(kind), tag.getInt("time"), input, output));
    }

    static boolean ready(BambooTrayBlockEntity tray, ServerLevel level, Batch batch) {
        byte[] states = BlockEntityData.saveWithoutMetadata(level.registryAccess(), tray).getByteArray("CompletionStates");
        int desired = batch.subtype() == BambooTrayRecipe.Subtype.DRYING ? 1 : 2;
        return batch.slot() < states.length && states[batch.slot()] == desired && ItemStack.matches(tray.getItem(batch.slot()), batch.output());
    }

    static boolean ours(BambooTrayBlockEntity tray, UUID colony) {
        CompoundTag tag = BlockEntities.data(tray).getCompound(KEY);
        return tag.hasUUID("colony") && tag.getUUID("colony").equals(colony);
    }

    static void clear(BambooTrayBlockEntity tray) { PersistentTags.get(tray).remove(KEY); tray.setChanged(); }
}

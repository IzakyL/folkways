package io.github.izakyl.folkways.vanilla.cookery.teapot;

import com.github.ysbbbbbb.kaleidoscopecookery.api.blockentity.ITeapot;
import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.TeapotBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.TeapotBlockEntity;
import io.github.izakyl.folkways.core.base.StackIdentity;
import io.github.izakyl.folkways.core.facility.api.control.InProgress;
import io.github.izakyl.folkways.core.world.api.BlockEntities;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

final class TeaBatch {
    private static final String KEY = "folkways.cookery.teapot";
    record Batch(UUID colony, UUID id, ResourceLocation recipe, ResourceLocation fluid, ItemStack ingredient,
                 ItemStack output, int time, boolean loaded, TeapotStation.Mode mode) {
        Batch(UUID colony, UUID id, ResourceLocation recipe, ResourceLocation fluid, ItemStack ingredient,
              ItemStack output, int time, boolean loaded) {
            this(colony, id, recipe, fluid, ingredient, output, time, loaded, TeapotStation.Mode.RECIPE);
        }
    }

    private TeaBatch() { }
    static void remember(TeapotBlockEntity pot, ServerLevel level, Batch batch) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("colony", batch.colony()); tag.putUUID("batch", batch.id());
        tag.putString("recipe", batch.recipe().toString()); tag.putString("fluid", batch.fluid().toString());
        tag.put("ingredient", StackIdentity.saveOptional(level.registryAccess(), batch.ingredient()));
        tag.put("output", StackIdentity.saveOptional(level.registryAccess(), batch.output())); tag.putInt("time", batch.time()); tag.putBoolean("loaded", batch.loaded());
        tag.putBoolean("mystery", batch.mode() == TeapotStation.Mode.MYSTERY);
        tag.put("state", NbtUtils.writeBlockState(pot.getBlockState().setValue(TeapotBlock.VARIANT, TeapotBlock.COMMON)));
        PersistentTags.get(pot).put(KEY, tag); pot.setChanged();
    }

    static Optional<Batch> read(TeapotBlockEntity pot, ServerLevel level) {
        CompoundTag tag = BlockEntities.data(pot).getCompound(KEY);
        if (!tag.hasUUID("batch") || !tag.hasUUID("colony") || !tag.contains("fluid", Tag.TAG_STRING)
                || !tag.contains("ingredient", Tag.TAG_COMPOUND) || !tag.contains("loaded", Tag.TAG_BYTE)
                || !tag.contains("mystery", Tag.TAG_BYTE) || !tag.contains("output", Tag.TAG_COMPOUND)
                || !tag.contains("recipe", Tag.TAG_STRING) || !tag.contains("state", Tag.TAG_COMPOUND)
                || !tag.contains("time", Tag.TAG_INT)) {
            return Optional.empty();
        }
        ResourceLocation recipe = ResourceLocation.tryParse(tag.getString("recipe"));
        ResourceLocation fluid = ResourceLocation.tryParse(tag.getString("fluid"));
        if (!tag.hasUUID("colony") || !tag.hasUUID("batch") || recipe == null || fluid == null || !pot.getTeaFluidId().equals(fluid)
                || !tag.contains("time", Tag.TAG_INT) || !tag.contains("loaded", Tag.TAG_BYTE)
                || !tag.contains("mystery", Tag.TAG_BYTE)
                || !tag.getCompound("state").equals(NbtUtils.writeBlockState(pot.getBlockState().setValue(TeapotBlock.VARIANT, TeapotBlock.COMMON)))) { return Optional.empty(); }
        ItemStack ingredient = StackIdentity.readOptional(level.registryAccess(), tag.getCompound("ingredient"));
        ItemStack output = StackIdentity.readOptional(level.registryAccess(), tag.getCompound("output"));
        boolean loaded = tag.getBoolean("loaded");
        if (ingredient.isEmpty() || output.isEmpty() || (loaded ? !ItemStack.matches(pot.getInput(), ingredient) : !pot.getInput().isEmpty())) { return Optional.empty(); }
        if (pot.getStatus() != ITeapot.PUT_INGREDIENT && (!loaded || !ItemStack.matches(pot.getResult(), output))) { return Optional.empty(); }
        return Optional.of(new Batch(tag.getUUID("colony"), tag.getUUID("batch"), recipe, fluid, ingredient, output, tag.getInt("time"), loaded,
            tag.getBoolean("mystery") ? TeapotStation.Mode.MYSTERY : TeapotStation.Mode.RECIPE));
    }

    static Optional<InProgress<ItemStack>> inProgress(TeapotBlockEntity pot, ServerLevel level, UUID colony, UUID id) {
        if (pot.getStatus() == ITeapot.FINISHED) {
            return Optional.empty();
        }
        return read(pot, level).filter(batch -> batch.loaded() && batch.colony().equals(colony)
                && batch.id().equals(id))
            .map(batch -> {
                double total = TeapotBlockEntity.INGREDIENT_TIME + (double) Math.max(1, batch.time());
                double remaining = Math.max(0, pot.getCurrentTick());
                if (pot.getStatus() == ITeapot.PUT_INGREDIENT) {
                    remaining += Math.max(1, batch.time());
                }
                return new InProgress<>(List.of(batch.ingredient()), Mth.clamp(1 - remaining / total, 0, 1));
            });
    }

    static boolean ours(TeapotBlockEntity pot, UUID colony) {
        CompoundTag tag = BlockEntities.data(pot).getCompound(KEY);
        return tag.hasUUID("colony") && tag.getUUID("colony").equals(colony);
    }

    static void clear(TeapotBlockEntity pot) { PersistentTags.get(pot).remove(KEY); pot.setChanged(); }
}

package io.github.izakyl.folkways.vanilla.cookery.tavern;

import com.github.ysbbbbbb.kaleidoscopetavern.init.ModFluids;
import com.github.ysbbbbbb.kaleidoscopetavern.init.ModItems;
import io.github.izakyl.folkways.core.facility.api.control.InProgress;
import io.github.izakyl.folkways.core.world.api.BlockEntities;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Ownership survives a cancelled task and a save; changed or player-owned batches are never adopted. */
final class TavernBatch {
    private static final String KEY = "folkways.cookery.tavern";
    // Remaining includes a bottle still at the tap; bottle is 0 absent, 1 empty, 2 filled.
    record Batch(UUID colony, UUID id, boolean barrel, int remaining, int bottle) {
        Batch(UUID colony, UUID id, boolean barrel) { this(colony, id, barrel, barrel ? 16 : 1, 0); }
    }

    private TavernBatch() { }
    static void remember(ServerLevel level, WorldPos at, Batch batch) {
        var be = level.getBlockEntity(at.block(level));
        CompoundTag tag = new CompoundTag();
        tag.putUUID("colony", batch.colony()); tag.putUUID("batch", batch.id()); tag.putBoolean("barrel", batch.barrel());
        tag.putInt("remaining", batch.remaining()); tag.putInt("bottle", batch.bottle());
        PersistentTags.get(be).put(KEY, tag); be.setChanged();
    }

    static Optional<Batch> read(ServerLevel level, WorldPos at, boolean barrel) {
        if (!at.in(level) || !level.isLoaded(at.block(level))) return Optional.empty();
        var be = level.getBlockEntity(at.block(level));
        if (be == null) return Optional.empty();
        var tag = BlockEntities.data(be).getCompound(KEY);
        if (!tag.hasUUID("colony") || !tag.hasUUID("batch") || !tag.contains("barrel", Tag.TAG_BYTE)
                || !tag.contains("remaining", Tag.TAG_INT) || !tag.contains("bottle", Tag.TAG_INT)
                || tag.getBoolean("barrel") != barrel) {
            return Optional.empty();
        }
        int remaining = tag.getInt("remaining");
        int bottle = tag.getInt("bottle");
        if (remaining < 1 || remaining > 16 || bottle < 0 || bottle > 2) return Optional.empty();
        boolean valid;
        if (barrel) {
            valid = TavernStation.tap(level, at).filter(tap -> {
                var state = level.getBlockState(tap.below());
                return bottle == 0 ? state.isAir() : state.getBlock().asItem() ==
                    (bottle == 1 ? ModItems.EMPTY_BOTTLE.get() : ModItems.WINE.get());
            }).isPresent() && TavernStation.barrel(level, at).filter(b -> !b.isOpen()
                && java.util.stream.IntStream.range(0, b.getIngredient().getSlots()).allMatch(i -> b.getIngredient().getStackInSlot(i).isEmpty())
                && (bottle == 2 && remaining == 1 ? b.getOutput().getStackInSlot(0).isEmpty() && b.getFluid().isEmpty() : b.isBrewing() ? b.getFluid().isEmpty() && TavernStation.recipe(true).equals(b.getRecipeId())
                    && b.getOutput().getStackInSlot(0).is(ModItems.WINE.get()) && b.getOutput().getStackInSlot(0).getCount() == remaining - (bottle == 2 ? 1 : 0)
                    : remaining == 16 && bottle == 0 && b.getFluid().getFluid().getFluid() == ModFluids.GRAPE_JUICE.get() && b.getFluid().getFluidAmount() == 4000
                        && b.getOutput().getStackInSlot(0).isEmpty())).isPresent();
        } else {
            valid = TavernStation.tub(level, at).filter(t -> {
                var stack = t.getItems().getStackInSlot(0);
                int count = stack.isEmpty() ? 0 : stack.getCount();
                return (stack.isEmpty() || stack.is(ModItems.GRAPE.get())) && count <= 8
                    && t.getFluidAmount() == (8 - count) * 125
                    && (t.getFluidAmount() == 0 || t.getFluid().getFluid().getFluid() == ModFluids.GRAPE_JUICE.get());
            }).isPresent();
        }
        return valid ? Optional.of(new Batch(tag.getUUID("colony"), tag.getUUID("batch"), barrel, remaining, bottle)) : Optional.empty();
    }

    static Optional<InProgress<ItemStack>> inProgress(ServerLevel level, WorldPos at, UUID colony, UUID id) {
        return TavernStation.barrel(level, at).filter(barrel -> barrel.getBrewLevel() < 2)
            .filter(barrel -> read(level, at, true).filter(batch -> batch.colony().equals(colony)
                && batch.id().equals(id) && batch.bottle() == 0).isPresent())
            .map(barrel -> {
                double stage = barrel.isBrewing() ? net.minecraft.util.Mth.clamp(
                    1 - barrel.getBrewTime() / (double) Math.max(1, barrel.getBrewTimeForLevel()), 0, 1) : 0;
                return new InProgress<>(List.of(new ItemStack(ModItems.GRAPE_BUCKET.get(), 4)),
                    net.minecraft.util.Mth.clamp((barrel.getBrewLevel() + stage) / 2, 0, 1));
            });
    }

    static void clear(ServerLevel level, WorldPos at) {
        var be = level.getBlockEntity(at.block(level));
        if (be != null) { PersistentTags.get(be).remove(KEY); be.setChanged(); }
    }
}

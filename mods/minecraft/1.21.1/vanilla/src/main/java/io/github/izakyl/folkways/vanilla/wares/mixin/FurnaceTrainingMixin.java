package io.github.izakyl.folkways.vanilla.wares.mixin;

import io.github.izakyl.folkways.vanilla.wares.FurnaceBatches;
import io.github.izakyl.folkways.vanilla.wares.FurnaceTraining;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class FurnaceTrainingMixin implements FurnaceTraining {
    @Shadow int cookingProgress;
    @Shadow int cookingTotalTime;
    @Unique private final FurnaceBatches folkways$batches = new FurnaceBatches();

    @Unique
    private ItemStack folkways$input() {
        return ((AbstractFurnaceBlockEntity) (Object) this).getItem(0);
    }

    @Override
    public long folkways$cookingTicks() {
        return folkways$batches.cookingTicks(cookingProgress, cookingTotalTime);
    }

    @Override
    public void folkways$removed() {
        folkways$batches.sync(folkways$input().getCount());
    }

    @Inject(method = "setItem", at = @At("HEAD"))
    private void folkways$replace(int slot, ItemStack next, CallbackInfo ci) {
        if (slot == 0) folkways$batches.replace(folkways$input(), next);
    }

    @Override
    public void folkways$loaded(int previousCount, int inserted, double speed) {
        folkways$batches.loaded(folkways$input(), previousCount, inserted, speed);
    }

    @Inject(method = "serverTick", at = @At("HEAD"))
    private static void folkways$accelerate(Level level, BlockPos pos, BlockState state,
            AbstractFurnaceBlockEntity furnace, CallbackInfo ci) {
        FurnaceTrainingMixin self = (FurnaceTrainingMixin) (Object) furnace;
        self.cookingProgress = self.folkways$batches.advance(furnace.getItem(0), state,
            self.cookingProgress, self.cookingTotalTime);
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"))
    private void folkways$save(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        folkways$batches.save(tag);
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void folkways$load(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        folkways$batches.load(tag, folkways$input());
    }
}

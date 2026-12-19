package io.github.izakyl.folkways.core.shell.mixin.chiselsandbits;

import io.github.izakyl.folkways.core.shell.chiselsandbits.CandBStructureCodec;
import io.github.izakyl.folkways.core.shell.chiselsandbits.SchematicBits;
import io.github.izakyl.folkways.core.shell.chiselsandbits.SchematicStatistics;
import io.github.izakyl.folkways.core.work.api.StructureCompat;
import java.util.Map;
import mod.chiselsandbits.api.block.storage.IStateEntryStorage;
import mod.chiselsandbits.api.blockinformation.IBlockInformation;
import mod.chiselsandbits.block.entities.ChiseledBlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChiseledBlockEntity.class, remap = false)
abstract class ChiseledBlockEntityMixin extends BlockEntity implements SchematicBits {
    private ChiseledBlockEntityMixin(net.minecraft.world.level.block.entity.BlockEntityType<?> type,
            net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        super(type, pos, state);
    }

    @Shadow private IStateEntryStorage storage;
    @Shadow private boolean isInitialized;
    @Shadow private CompoundTag lastTag;

    @Override
    public IStateEntryStorage folkways$storage() {
        return storage;
    }

    @Unique private boolean folkways$valid;
    @Unique private boolean folkways$pendingStatistics;
    @Unique private Map<IBlockInformation, Integer> folkways$counts = Map.of();

    @Inject(method = { "setLevel", "method_31662", "m_142339_" }, at = @At("RETURN"), require = 1)
    private void folkways$finishStatistics(net.minecraft.world.level.Level level, CallbackInfo ci) {
        if (folkways$pendingStatistics) {
            var self = (ChiseledBlockEntity) (Object) this;
            ((SchematicStatistics) self.getStatistics())
                .folkways$recalculate(storage);
            folkways$pendingStatistics = false;
        }
    }

    @Inject(method = { "setChanged", "method_5431", "m_6596_" }, at = @At("HEAD"), require = 1)
    private void folkways$invalidateCounts(CallbackInfo ci) {
        folkways$counts = Map.of();
    }

    @Override
    public boolean folkways$valid() {
        return folkways$valid;
    }

    @Override
    public Map<IBlockInformation, Integer> folkways$counts() {
        return folkways$counts;
    }

    @Inject(method = { "saveAdditional", "method_11007", "m_183515_" }, at = @At("RETURN"), require = 1)
    private void folkways$saveResolution(CompoundTag tag, CallbackInfo ci) {
        if (storage.getSize() != 16) {
            tag.putInt("folkways_core:resolution", storage.getSize());
            tag.putBoolean("folkways_core:schematic", true);
        }
    }

    @Inject(method = { "load", "method_11014", "m_142466_" }, at = @At("HEAD"), cancellable = true, require = 1)
    private void folkways$readSchematic(CompoundTag tag, CallbackInfo ci) {
        BlockEntity self = (BlockEntity) (Object) this;
        if (!tag.getBoolean("folkways_core:schematic")) {
            // Chunk restoration keeps C&B's queued read and statistics until a real level is attached.
            return;
        }
        folkways$valid = false;
        folkways$counts = Map.of();
        try {
            var decoded = CandBStructureCodec.validated(tag);
            storage = decoded.storage();
            folkways$counts = decoded.counts();
            if (self.getLevel() != null) {
                var statistics = ((ChiseledBlockEntity) self).getStatistics();
                ((SchematicStatistics) statistics).folkways$recalculate(storage);
            }
            folkways$pendingStatistics = self.getLevel() == null;
            isInitialized = true;
            lastTag = tag.copy();
            folkways$valid = true;
        } catch (RuntimeException invalid) {
            if (invalid instanceof StructureCompat.Failure budget) {
                throw budget;
            }
            // Keep invalid data so placement cannot silently turn it into an empty, free block.
            lastTag = tag.copy();
        }
        ci.cancel();
    }
}

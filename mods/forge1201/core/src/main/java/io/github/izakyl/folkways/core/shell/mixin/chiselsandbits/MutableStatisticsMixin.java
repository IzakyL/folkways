package io.github.izakyl.folkways.core.shell.mixin.chiselsandbits;

import io.github.izakyl.folkways.core.shell.chiselsandbits.SchematicStatistics;
import mod.chiselsandbits.api.block.storage.IStateEntryStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(targets = "mod.chiselsandbits.block.entities.ChiseledBlockEntity$MutableStatistics", remap = false)
abstract class MutableStatisticsMixin implements SchematicStatistics {
    @Unique private boolean folkways$reading;

    @Invoker("recalculate")
    protected abstract void folkways$refresh(IStateEntryStorage source, boolean updateWorld);

    @Override
    public void folkways$recalculate(IStateEntryStorage storage) {
        folkways$reading = true;
        try {
            folkways$refresh(storage, true);
        } finally {
            folkways$reading = false;
        }
    }

    @ModifyVariable(method = "updatePrimaryState", at = @At("HEAD"), argsOnly = true)
    private boolean folkways$onlyReadStatistics(boolean updateWorld) {
        return updateWorld && !folkways$reading;
    }
}

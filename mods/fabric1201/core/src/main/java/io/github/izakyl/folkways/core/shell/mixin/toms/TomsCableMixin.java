package io.github.izakyl.folkways.core.shell.mixin.toms;

import com.tom.storagemod.tile.AbstractInventoryCableConnectorBlockEntity;
import io.github.izakyl.folkways.core.shell.toms.TomsStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = AbstractInventoryCableConnectorBlockEntity.class, remap = false)
abstract class TomsCableMixin {
    @Inject(method = "getPointedAt", at = @At("RETURN"))
    private void folkways$member(BlockPos pos, Direction side, CallbackInfoReturnable<Storage<ItemVariant>> result) {
        var level = ((BlockEntity) (Object) this).getLevel();
        if (level != null && level.hasChunkAt(pos)) {
            TomsStorage.remember(result.getReturnValue(), level.getBlockEntity(pos));
        }
    }
}

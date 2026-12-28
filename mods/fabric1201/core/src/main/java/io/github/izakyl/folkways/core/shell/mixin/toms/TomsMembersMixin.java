package io.github.izakyl.folkways.core.shell.mixin.toms;

import com.tom.storagemod.tile.InventoryConnectorBlockEntity;
import io.github.izakyl.folkways.core.shell.toms.TomsStorage;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = InventoryConnectorBlockEntity.class, remap = false)
abstract class TomsMembersMixin {
    @Redirect(method = "updateServer", at = @At(value = "INVOKE",
        target = "Lnet/fabricmc/fabric/api/lookup/v1/block/BlockApiLookup;find"))
    private Object folkways$member(BlockApiLookup<Storage<ItemVariant>, Direction> lookup, Level level,
            BlockPos pos, BlockState state, BlockEntity block, Object side) {
        var storage = lookup.find(level, pos, state, block, (Direction) side);
        TomsStorage.remember(storage, block);
        return storage;
    }
}

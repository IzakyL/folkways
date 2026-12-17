package io.github.izakyl.folkways.core.shell.mixin.toms;

import com.tom.storagemod.tile.AbstractInventoryCableConnectorBlockEntity;
import com.tom.storagemod.tile.InventoryConnectorBlockEntity;
import io.github.izakyl.folkways.core.shell.toms.TomsIntegration;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Tom's 1.7 keeps only the capability, so record its owner when the connector discovers it.
@Pseudo
@Mixin(value = { InventoryConnectorBlockEntity.class, AbstractInventoryCableConnectorBlockEntity.class }, remap = false)
abstract class TomsMembersMixin {
    @Redirect(method = { "updateServer", "getPointedAt" }, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/entity/BlockEntity;getCapability(Lnet/minecraftforge/common/capabilities/Capability;Lnet/minecraft/core/Direction;)Lnet/minecraftforge/common/util/LazyOptional;"))
    private <T> LazyOptional<T> folkways$member(BlockEntity block, Capability<T> capability, Direction side) {
        LazyOptional<T> handler = block.getCapability(capability, side);
        if (capability == ForgeCapabilities.ITEM_HANDLER && handler.isPresent()) {
            TomsIntegration.remember(handler, block);
        }
        return handler;
    }
}

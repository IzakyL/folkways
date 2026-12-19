package io.github.izakyl.folkways.core.shell.mixin;

import com.tom.storagemod.inventory.PlatformInventoryAccess.BlockInventoryAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = BlockInventoryAccess.class, remap = false)
public interface TomsInventoryAccessor {

    @Accessor("cache")
    BlockApiCache<?, Direction> folkways$inventory();

    default BlockPos folkways$position(ServerLevel level) {
        var cache = folkways$inventory();
        return cache != null && cache.getWorld() == level ? cache.getPos() : null;
    }
}

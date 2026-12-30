package io.github.izakyl.folkways.core.shell.toms;

import com.tom.storagemod.inventory.PlatformInventoryAccess.BlockInventoryAccess;
import io.github.izakyl.folkways.core.shell.mixin.TomsInventoryAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

// A mixin accessor targeting a class must contain only accessor methods.
final class TomsInventoryPosition {
    private TomsInventoryPosition() {
    }

    static BlockPos local(BlockInventoryAccess block, ServerLevel level) {
        var cache = ((TomsInventoryAccessor) block).folkways$inventory();
        return cache != null && cache.getWorld() == level ? cache.getPos() : null;
    }
}

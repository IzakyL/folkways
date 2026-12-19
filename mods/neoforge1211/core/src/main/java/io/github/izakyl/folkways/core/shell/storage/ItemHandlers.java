package io.github.izakyl.folkways.core.shell.storage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

public final class ItemHandlers {
    private ItemHandlers() {
    }

    public static IItemHandler at(ServerLevel level, BlockPos target, Direction side) {
        return level.getCapability(Capabilities.ItemHandler.BLOCK, target, side);
    }
}

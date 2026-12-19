package io.github.izakyl.folkways.core.shell.storage;

import io.github.izakyl.folkways.core.facility.internal.CapabilityPorts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

public final class ItemHandlers {
    private ItemHandlers() {
    }

    public static IItemHandler at(ServerLevel level, BlockPos target, Direction side) {
        return CapabilityPorts.getCapability(level, ForgeCapabilities.ITEM_HANDLER, target, side);
    }
}

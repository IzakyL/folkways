package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.facility.internal.CapabilityPorts;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

record ContainerView(IItemHandler items, Optional<Direction> side) {
    static Optional<ContainerView> at(ServerLevel level, BlockPos cell, Direction side) {
        IItemHandler items = CapabilityPorts.getCapability(level, ForgeCapabilities.ITEM_HANDLER, cell, side);
        return Optional.ofNullable(items).map(handler -> new ContainerView(handler, Optional.ofNullable(side)));
    }
}

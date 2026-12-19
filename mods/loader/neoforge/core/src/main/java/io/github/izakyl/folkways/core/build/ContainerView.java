package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.NativeHandlers;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.items.IItemHandler;

record ContainerView(IItemHandler items, Optional<Direction> side) {
    static Optional<ContainerView> at(ServerLevel level, BlockPos cell, Direction side) {
        IItemHandler items = NativeHandlers.items(level, cell, side);
        return Optional.ofNullable(items).map(handler -> new ContainerView(handler, Optional.ofNullable(side)));
    }
}

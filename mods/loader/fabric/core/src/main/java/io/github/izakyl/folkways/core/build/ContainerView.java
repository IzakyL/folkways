package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.facility.internal.StorageSlots;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

record ContainerView(StorageSlots items, Optional<Direction> side) {
    static Optional<ContainerView> at(ServerLevel level, BlockPos cell, Direction side) {
        return Optional.ofNullable(StorageSlots.find(level, cell, side))
            .map(items -> new ContainerView(items, Optional.ofNullable(side)));
    }
}

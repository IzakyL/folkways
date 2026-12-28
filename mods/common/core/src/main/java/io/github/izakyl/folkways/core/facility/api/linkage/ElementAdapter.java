package io.github.izakyl.folkways.core.facility.api.linkage;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Describes the output ports and transfers of a world element without changing the world. */
@FunctionalInterface
public interface ElementAdapter {
    Optional<Linkage.Element> describe(ServerLevel level, BlockPos position, BlockPos incoming);
}

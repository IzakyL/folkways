package io.github.izakyl.folkways.core.build.draft;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** A ship block may report located operational concerns without preventing its operation. */
public interface ShipDiagnostics {
    List<String> shipWarnings(ServerLevel level, BlockPos position);
}

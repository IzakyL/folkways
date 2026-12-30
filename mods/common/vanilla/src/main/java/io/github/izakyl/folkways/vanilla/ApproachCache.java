package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Geometry is watched immediately, but read only outside the block setter. */
public final class ApproachCache implements AutoCloseable {
    public static final long GEOMETRY = Interests.SOLID | Interests.PASSABLE
        | Interests.FOOTING;

    private final Map<WorldPos, Entry> entries = new LinkedHashMap<>();

    public Optional<Stances> get(ServerLevel level, WorldPos at) {
        BlockPos cell = at.block(level);
        Entry entry = entries.get(at);
        if (entry == null || entry.level != level || !entry.cell.equals(cell)) {
            if (entry != null) {
                entry.handle.close();
            }
            entry = new Entry(level, cell);
            entries.put(at, entry);
        }
        return entry.get();
    }

    public void retain(Set<WorldPos> present) {
        entries.entrySet().removeIf(entry -> {
            if (present.contains(entry.getKey())) {
                return false;
            }
            entry.getValue().handle.close();
            return true;
        });
    }

    @Override
    public void close() {
        retain(Set.of());
    }

    private static final class Entry {
        final ServerLevel level;
        final BlockPos cell;
        final BlockWatch.Handle handle;
        boolean dirty = true;
        Set<BlockPos> geometry = Set.of();

        Entry(ServerLevel level, BlockPos cell) {
            this.level = level;
            this.cell = cell.immutable();
            handle = BlockWatch.immediate(level, Reach.workableShape(cell), GEOMETRY, changes -> dirty = true);
        }

        Optional<Stances> get() {
            if (dirty) {
                dirty = false;
                geometry = Reach.geometryCells(level, cell);
            }
            // Footing restrictions, moving keepouts and frame membership can change without changing block states.
            return Stances.of(level, geometry.stream().filter(feet -> Footing.allowedAt(level, feet)).toList());
        }
    }
}

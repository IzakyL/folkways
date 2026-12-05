package io.github.izakyl.folkways.vanilla.cookery.seeds;

import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

final class GrassIndex implements AutoCloseable {
    private static final long SHORT_GRASS = Interests.register("seed_short_grass", state -> state.is(Blocks.SHORT_GRASS));
    final ServerLevel level;
    final Set<BlockPos> ground;
    private final Set<BlockPos> dirty = new LinkedHashSet<>();
    private final TreeSet<BlockPos> grass = new TreeSet<>();
    private final BlockWatch.Handle watch;

    GrassIndex(ServerLevel level, Set<BlockPos> ground) {
        this.level = level;
        this.ground = Set.copyOf(ground);
        dirty.addAll(ground);
        watch = BlockWatch.immediate(level, BlockWatch.Shape.cells(ground.stream().map(BlockPos::above).toList()),
            SHORT_GRASS, this::changed);
    }

    private void changed(List<BlockWatch.Change> changes) {
        for (var change : changes) {
            if (!change.rebuild()) {
                dirty.add(change.cell().below());
            } else if (change.section() == null) {
                dirty.addAll(ground);
            } else {
                for (BlockPos cell : ground) {
                    if (SectionPos.of(cell.above()).equals(change.section())) {
                        dirty.add(cell);
                    }
                }
            }
        }
    }

    Optional<BlockPos> first() {
        for (BlockPos cell : dirty) {
            if (level.isLoaded(cell.above()) && level.getBlockState(cell.above()).is(Blocks.SHORT_GRASS)) {
                grass.add(cell);
            } else {
                grass.remove(cell);
            }
        }
        dirty.clear();
        return grass.stream().findFirst();
    }

    @Override
    public void close() {
        watch.close();
    }
}

package io.github.izakyl.folkways.core.world.api;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Compatibility wrappers for consumers that only need to invalidate a reading. */
public final class BlockChanges {

    public interface Heard extends AutoCloseable {
        @Override
        void close();
    }

    private BlockChanges() {
    }

    public static Heard listen(ServerLevel level, BoundingBox box, Consumer<BlockPos> told) {
        BlockWatch.Handle handle = BlockWatch.immediate(level, BlockWatch.Shape.box(box), Interests.ANY, changes -> {
            for (BlockWatch.Change change : changes) {
                if (change.rebuild()) {
                    told.accept(new BlockPos(box.minX(), box.minY(), box.minZ()));
                } else {
                    told.accept(change.cell());
                }
            }
        });
        return handle::close;
    }

    public static Heard listen(ServerLevel level, BlockWatch.Shape shape, Consumer<BlockPos> told, Runnable rebuild) {
        BlockWatch.Handle handle = BlockWatch.immediate(level, shape, Interests.ANY, changes -> {
            for (BlockWatch.Change change : changes) {
                if (change.rebuild()) {
                    rebuild.run();
                } else {
                    told.accept(change.cell());
                }
            }
        });
        return handle::close;
    }

    public static Heard afterWrites(ServerLevel level, BoundingBox box, Runnable observe) {
        BlockWatch.Handle handle = BlockWatch.watch(level, BlockWatch.Shape.box(box), Interests.ANY,
            changes -> observe.run());
        return handle::close;
    }
}

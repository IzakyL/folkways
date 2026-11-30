package io.github.izakyl.folkways.core.world.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Hears every block set in a box of a level, on the server thread, as it is set. A listener is told inside the
 * setting itself, so it notes the cell and does its work later rather than touching the world there.
 */
public final class BlockChanges {

    public interface Heard extends AutoCloseable {

        @Override
        void close();
    }

    private record Listener(BoundingBox box, Consumer<BlockPos> told) {
    }

    private static final Map<ServerLevel, List<Listener>> LISTENING = new WeakHashMap<>();

    private BlockChanges() {
    }

    public static Heard listen(ServerLevel level, BoundingBox box, Consumer<BlockPos> told) {
        Listener listener = new Listener(box, told);
        LISTENING.computeIfAbsent(level, ignored -> new ArrayList<>()).add(listener);
        return () -> {
            List<Listener> listeners = LISTENING.get(level);
            if (listeners != null && listeners.remove(listener) && listeners.isEmpty()) {
                LISTENING.remove(level);
            }
        };
    }

    public static Heard afterWrites(ServerLevel level, BoundingBox box, Runnable observe) {
        // Native setters can make several dependent changes before the final block is in place.
        class Deferred implements Consumer<BlockPos> {
            boolean queued;
            boolean closed;

            @Override
            public void accept(BlockPos cell) {
                if (!queued && !closed) {
                    queued = true;
                    var server = level.getServer();
                    server.tell(new TickTask(server.getTickCount(), () -> {
                        queued = false;
                        if (!closed) {
                            observe.run();
                        }
                    }));
                }
            }
        }
        Deferred deferred = new Deferred();
        Heard pending = listen(level, box, deferred);
        return () -> {
            deferred.closed = true;
            pending.close();
        };
    }

    public static void changed(ServerLevel level, BlockPos cell) {
        Fields.changed(level, cell);
        List<Listener> listeners = LISTENING.get(level);
        if (listeners == null) {
            return;
        }
        for (Listener listener : List.copyOf(listeners)) {
            if (listener.box().isInside(cell)) {
                listener.told().accept(cell.immutable());
            }
        }
    }
}

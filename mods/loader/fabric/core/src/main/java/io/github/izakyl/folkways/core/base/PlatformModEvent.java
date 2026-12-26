package io.github.izakyl.folkways.core.base;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Setup events are dispatched after all Folkways extension entrypoints have run. */
public abstract class PlatformModEvent {
    private static final List<Consumer<PlatformModEvent>> LISTENERS = new CopyOnWriteArrayList<>();

    public static <T extends PlatformModEvent> void listen(Class<T> type, Consumer<T> listener) {
        LISTENERS.add(event -> {
            if (type.isInstance(event)) {
                listener.accept(type.cast(event));
            }
        });
    }

    public final void post() {
        for (var listener : LISTENERS) {
            listener.accept(this);
        }
    }
}

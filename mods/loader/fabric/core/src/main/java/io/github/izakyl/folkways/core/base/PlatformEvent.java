package io.github.izakyl.folkways.core.base;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Fabric listeners receive the shared gameplay events in registration order. */
public abstract class PlatformEvent {
    private static final List<Consumer<PlatformEvent>> LISTENERS = new CopyOnWriteArrayList<>();

    public static <T extends PlatformEvent> void listen(Class<T> type, Consumer<T> listener) {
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

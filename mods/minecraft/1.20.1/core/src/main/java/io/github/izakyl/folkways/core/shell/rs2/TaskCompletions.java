package io.github.izakyl.folkways.core.shell.rs2;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

// RS1 removes both cancelled and completed tasks from its queue. Only update() returning true
// authorizes a colony to collect products. An abandoned order must not retain its task forever.
public final class TaskCompletions {
    private static final Map<UUID, Boolean> ORDERS = new WeakHashMap<>();

    private TaskCompletions() {
    }

    static synchronized void watch(UUID task) {
        ORDERS.put(task, false);
    }

    public static synchronized void completed(UUID task) {
        ORDERS.replace(task, true);
    }

    static synchronized boolean finish(UUID task) {
        return Boolean.TRUE.equals(ORDERS.remove(task));
    }
}

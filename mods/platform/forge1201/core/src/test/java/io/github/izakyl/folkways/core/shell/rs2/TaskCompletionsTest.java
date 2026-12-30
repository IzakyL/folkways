package io.github.izakyl.folkways.core.shell.rs2;

import java.util.UUID;
import org.junit.Test;

import static org.junit.Assert.*;

public class TaskCompletionsTest {
    @Test
    public void aDisappearedOrderCannotCollectExistingStock() {
        UUID order = UUID.randomUUID();
        TaskCompletions.watch(order);
        TaskCompletions.completed(UUID.randomUUID());
        assertFalse(TaskCompletions.finish(order));
        TaskCompletions.completed(order);
        assertFalse(TaskCompletions.finish(order));
    }

    @Test
    public void aFinishedOrderCanCollectOnlyOnce() {
        UUID order = UUID.randomUUID();
        TaskCompletions.watch(order);
        TaskCompletions.completed(UUID.fromString(order.toString()));
        assertTrue(TaskCompletions.finish(order));
        assertFalse(TaskCompletions.finish(order));
    }
}

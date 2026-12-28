package io.github.izakyl.folkways.core.resident.api;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;

// A borrowed tool is kept only while a task owns it. Once released it is ordinary cargo again, so the
// resident can return the same physical stack to a store rather than keeping a tool for every trade.
public final class TaskTools {

    public interface Access {

        void keep(UUID task, UUID resident, Predicate<ItemStack> matches, boolean due);

        void release(UUID task);

        boolean holds(UUID resident, ItemStack stack);

        boolean owes(UUID resident);

        Optional<UUID> loanOf(UUID resident, ItemStack stack);
    }

    private static Access access;

    private TaskTools() {
    }

    public static void install(Access installed) {
        access = Objects.requireNonNull(installed);
    }

    public static void keep(UUID task, UUID resident, Predicate<ItemStack> matches) {
        access.keep(task, resident, matches, false);
    }

    /** Keeps a tool the resident has physically borrowed and is to take back once the work with it is over. */
    public static void borrow(UUID loan, UUID resident, Predicate<ItemStack> matches) {
        access.keep(loan, resident, matches, true);
    }

    /** Whether the resident still has a borrowed tool to take back, in its pack or worn. */
    public static boolean owes(UUID resident) {
        return access.owes(resident);
    }

    /** The loan under which the resident has this tool and is to take it back. */
    public static Optional<UUID> loanOf(UUID resident, ItemStack stack) {
        return access.loanOf(resident, stack);
    }

    public static void release(UUID task) {
        access.release(task);
    }

    public static boolean holds(UUID resident, ItemStack stack) {
        return access.holds(resident, stack);
    }
}

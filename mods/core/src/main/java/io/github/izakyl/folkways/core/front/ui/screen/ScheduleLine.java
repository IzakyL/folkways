package io.github.izakyl.folkways.core.front.ui.screen;

import io.github.izakyl.folkways.core.schedule.api.ScheduleClock;
import io.github.izakyl.folkways.core.schedule.api.ScheduleKind;
import net.minecraft.network.chat.Component;

/** The one line a resident's schedule is told in: the plan they follow, whether they keep to their own slots, and
 * the slot in hand with the one after it. */
final class ScheduleLine {

    private ScheduleLine() {
    }

    static Component of(Component plan, boolean own, String slots, int current) {
        return Component.translatable("folkways.schedule.resident.line",
            plan,
            Component.translatable(own ? "folkways.schedule.resident.own" : "folkways.schedule.resident.follows"),
            slot(slots, current),
            slot(slots, ScheduleClock.next(current)));
    }

    /** One slot as a player reads it: its number, its hours and what it holds. */
    static Component slot(String slots, int slot) {
        ScheduleKind kind = slot >= 0 && slot < slots.length()
            ? ScheduleKind.ofLetter(slots.charAt(slot)).orElse(ScheduleKind.WORK) : ScheduleKind.WORK;
        return Component.translatable("folkways.schedule.resident.slot",
            slot + 1, ScheduleClock.range(slot), Component.translatable("folkways.schedule.kind." + kind.key()));
    }
}

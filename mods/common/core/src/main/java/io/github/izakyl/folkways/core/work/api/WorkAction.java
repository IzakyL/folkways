package io.github.izakyl.folkways.core.work.api;

import io.github.izakyl.folkways.core.resident.api.Doing;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;

// One executable action, either a planned node or a private step inside a holding.
public interface WorkAction {

    ActionSpec spec();

    default Doing.Wares wares() {
        return spec().wares();
    }

    // Short local actions can use locomotion directly instead of planning a multimodal journey.
    default boolean directTravel() {
        return false;
    }

    default boolean staysAtWorkSite() {
        return false;
    }

    // Whether this body may take the work's seat, when its stance is one; asked on arrival, before it sits down.
    default boolean admits(ServerLevel level, Mob body) {
        return true;
    }

    // Actions that can resume a finite wind-up keep the ticks already performed when suspended.
    default boolean resumesWindup() {
        return false;
    }

    // Extra elapsed time since the last wind-up tick, consumed once before the gesture advances.
    default int takeWindupAdvance() {
        return 0;
    }

    Outcome commit(ServerLevel level, Worker who);
}

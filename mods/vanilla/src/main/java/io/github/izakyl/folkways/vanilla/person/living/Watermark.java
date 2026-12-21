package io.github.izakyl.folkways.vanilla.person.living;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

final class Watermark {

    private final int holdAt;
    private final int urgentAt;
    private final int restoreTo;
    private final boolean rising;

    private final Set<UUID> engaged = new HashSet<>();

    Watermark(int holdAt, int urgentAt, int restoreTo) {
        this.holdAt = holdAt;
        this.urgentAt = urgentAt;
        this.restoreTo = restoreTo;
        // Fatigue rises towards urgency, while food level falls towards it.
        this.rising = urgentAt > restoreTo;
        checkHold(holdAt);
    }

    private void checkHold(int hold) {
        boolean valid = rising ? restoreTo < hold && hold <= urgentAt : urgentAt <= hold && hold < restoreTo;
        if (!valid) {
            throw new IllegalArgumentException("hold " + hold + " must lie between restoration "
                + restoreTo + " (exclusive) and urgency " + urgentAt + " (inclusive)");
        }
    }

    record Reading(boolean engaged, int holdAt, int urgentAt, int restoreTo) {
    }

    Reading reading(UUID resident) {
        return new Reading(engaged.contains(resident), holdAt, urgentAt, restoreTo);
    }

    boolean holds(UUID who, int value) {
        return holds(who, value, holdAt);
    }

    // A mark that moves with the hour; once engaged, only restoration lets go.
    boolean holds(UUID who, int value, int hold) {
        checkHold(hold);
        if (rising ? value <= restoreTo : value >= restoreTo) {
            engaged.remove(who);
            return false;
        }
        if (rising ? value >= hold : value <= hold) {
            engaged.add(who);
            return true;
        }
        return engaged.contains(who);
    }

    boolean urgent(int value) {
        return rising ? value >= urgentAt : value <= urgentAt;
    }

    void forget(UUID resident) {
        engaged.remove(resident);
    }

    void forget() {
        engaged.clear();
    }

    void retain(Set<UUID> who) {
        engaged.retainAll(who);
    }
}

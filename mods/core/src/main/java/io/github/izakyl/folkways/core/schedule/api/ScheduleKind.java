package io.github.izakyl.folkways.core.schedule.api;

import java.util.Optional;

/** What a resident does in one slot of the day. Sleep may sit in any slot, in one run of at most three. */
public enum ScheduleKind {
    WORK("work", 'W'),
    LEISURE("leisure", 'L'),
    SLEEP("sleep", 'S');

    private final String key;
    private final char letter;

    ScheduleKind(String key, char letter) {
        this.key = key;
        this.letter = letter;
    }

    public String key() {
        return key;
    }

    /** The letter a slot shows, so a slot never reads by colour alone. */
    public char letter() {
        return letter;
    }

    /** The kind a saved slot letter stands for. */
    public static Optional<ScheduleKind> ofLetter(char letter) {
        for (ScheduleKind kind : values()) {
            if (kind.letter == letter) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }

    public static Optional<ScheduleKind> ofKey(String key) {
        for (ScheduleKind kind : values()) {
            if (kind.key.equals(key)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}

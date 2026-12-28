package io.github.izakyl.folkways.talk.client;

final class TalkBudget {

    private int active;

    boolean allows(boolean enabled, boolean member, int maximum) {
        return enabled && member && active < maximum;
    }

    void start() {
        active++;
    }

    void finish() {
        active--;
    }
}

package io.github.izakyl.folkways.core.build.draft;

public enum Fit {
    SOLID,

    STEPPED,

    LAYERED,

    CONNECTED;

    boolean partial() {
        return this == STEPPED || this == LAYERED;
    }
}

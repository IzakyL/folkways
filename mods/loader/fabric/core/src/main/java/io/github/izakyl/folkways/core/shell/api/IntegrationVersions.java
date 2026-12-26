package io.github.izakyl.folkways.core.shell.api;

/** Loader-specific release ranges. A missing range excludes the integration from startup and config. */
final class IntegrationVersions {
    static final String VALKYRIEN_SKIES = "[2.4.11]";
    static final String CREATE = "[6.0.8,6.1)";
    static final String CBC = "[5.11.4]";
    static final String CREATE_LIBERATE = null;
    static final String LOOTR = null;
    static final String MODULAR_GOLEMS = null;
    static final String EPIC_FIGHT = null;
    static final String CHISELS_AND_BITS = "[20.1.20],[21.1.43],[21.11.45]";
    static final String COOKERY = "[1.0.1-fabric+mc1.20.1],[1.0.1-fabric+mc1.21.1]";
    static final String TAVERN = null;
    static final String CARTS = null;
    static final String TACZ = null;

    private IntegrationVersions() {
    }
}

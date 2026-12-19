package io.github.izakyl.folkways.core;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class FolkwaysClientConfig extends FolkwaysClientSettings {
    public static final ModConfigSpec SPEC = BUILDER.spec();

    private FolkwaysClientConfig() {
    }
}

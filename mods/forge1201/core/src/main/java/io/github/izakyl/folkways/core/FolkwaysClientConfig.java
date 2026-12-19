package io.github.izakyl.folkways.core;

import net.minecraftforge.common.ForgeConfigSpec;

public final class FolkwaysClientConfig extends FolkwaysClientSettings {
    public static final ForgeConfigSpec SPEC = BUILDER.spec();

    private FolkwaysClientConfig() {
    }
}

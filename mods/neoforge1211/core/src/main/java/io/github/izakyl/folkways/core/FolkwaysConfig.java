package io.github.izakyl.folkways.core;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class FolkwaysConfig extends FolkwaysSettings {
    public static final ModConfigSpec.EnumValue<BuildingScripts> BUILDING_SCRIPTS =
        (ModConfigSpec.EnumValue<BuildingScripts>) FolkwaysSettings.BUILDING_SCRIPTS;
    public static final ModConfigSpec SPEC = BUILDER.spec();

    private FolkwaysConfig() {
    }
}

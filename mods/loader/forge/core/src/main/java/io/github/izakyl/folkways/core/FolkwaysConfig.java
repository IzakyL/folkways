package io.github.izakyl.folkways.core;

import net.minecraftforge.common.ForgeConfigSpec;

public final class FolkwaysConfig extends FolkwaysSettings {
    public static final ForgeConfigSpec.EnumValue<BuildingScripts> BUILDING_SCRIPTS =
        (ForgeConfigSpec.EnumValue<BuildingScripts>) FolkwaysSettings.BUILDING_SCRIPTS;
    public static final ForgeConfigSpec SPEC = BUILDER.spec();

    private FolkwaysConfig() {
    }
}

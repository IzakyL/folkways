package io.github.izakyl.folkways.core.shell.chiselsandbits;

import net.minecraftforge.common.ForgeConfigSpec;

public final class CandBConfig extends CandBSettings {
    public static final ForgeConfigSpec.IntValue DECODE_BYTES = (ForgeConfigSpec.IntValue) CandBSettings.DECODE_BYTES;
    public static final ForgeConfigSpec.IntValue MATERIALS = (ForgeConfigSpec.IntValue) CandBSettings.MATERIALS;
    public static final ForgeConfigSpec.IntValue PROCESSING_MILLIS = (ForgeConfigSpec.IntValue) CandBSettings.PROCESSING_MILLIS;
    public static final ForgeConfigSpec.IntValue BLUEPRINT_READS = (ForgeConfigSpec.IntValue) CandBSettings.BLUEPRINT_READS;
    public static final ForgeConfigSpec.IntValue BLUEPRINT_BYTES = (ForgeConfigSpec.IntValue) CandBSettings.BLUEPRINT_BYTES;
    public static final ForgeConfigSpec.IntValue BLUEPRINT_MILLIS = (ForgeConfigSpec.IntValue) CandBSettings.BLUEPRINT_MILLIS;
    public static final ForgeConfigSpec SPEC = BUILDER.spec();

    private CandBConfig() {
    }
}

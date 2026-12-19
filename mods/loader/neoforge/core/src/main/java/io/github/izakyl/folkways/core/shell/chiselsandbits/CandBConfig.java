package io.github.izakyl.folkways.core.shell.chiselsandbits;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class CandBConfig extends CandBSettings {
    public static final ModConfigSpec.IntValue DECODE_BYTES = (ModConfigSpec.IntValue) CandBSettings.DECODE_BYTES;
    public static final ModConfigSpec.IntValue MATERIALS = (ModConfigSpec.IntValue) CandBSettings.MATERIALS;
    public static final ModConfigSpec.IntValue PROCESSING_MILLIS = (ModConfigSpec.IntValue) CandBSettings.PROCESSING_MILLIS;
    public static final ModConfigSpec.IntValue BLUEPRINT_READS = (ModConfigSpec.IntValue) CandBSettings.BLUEPRINT_READS;
    public static final ModConfigSpec.IntValue BLUEPRINT_BYTES = (ModConfigSpec.IntValue) CandBSettings.BLUEPRINT_BYTES;
    public static final ModConfigSpec.IntValue BLUEPRINT_MILLIS = (ModConfigSpec.IntValue) CandBSettings.BLUEPRINT_MILLIS;
    public static final ModConfigSpec SPEC = BUILDER.spec();

    private CandBConfig() {
    }
}

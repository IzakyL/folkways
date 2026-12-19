package io.github.izakyl.folkways.core.shell.chiselsandbits;

import net.minecraftforge.common.ForgeConfigSpec;

public final class CandBConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue DECODE_BYTES;
    public static final ForgeConfigSpec.IntValue MATERIALS;
    public static final ForgeConfigSpec.IntValue PROCESSING_MILLIS;
    public static final ForgeConfigSpec.IntValue BLUEPRINT_READS;
    public static final ForgeConfigSpec.IntValue BLUEPRINT_BYTES;
    public static final ForgeConfigSpec.IntValue BLUEPRINT_MILLIS;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        DECODE_BYTES = builder.comment("Maximum decompressed bytes in one schematic cell.")
            .defineInRange("decodeBytes", 1048576, 16384, 8388608);
        MATERIALS = builder.comment("Maximum distinct bit materials in one schematic cell.")
            .defineInRange("materials", 256, 1, 4096);
        PROCESSING_MILLIS = builder.comment("Maximum time spent decoding and counting one schematic cell, in milliseconds.")
            .defineInRange("processingMillis", 1000, 10, 5000);
        BLUEPRINT_READS = builder.comment("Maximum voxel payload reads in one blueprint operation, excluding previously validated content.")
            .defineInRange("blueprintReads", 4096, 1, 65536);
        BLUEPRINT_BYTES = builder.comment("Maximum cumulative decoded bytes in one blueprint operation, excluding previously validated content.")
            .defineInRange("blueprintBytes", 16777216, 16384, 67108864);
        BLUEPRINT_MILLIS = builder.comment("Maximum synchronous voxel processing time in one blueprint operation, in milliseconds.")
            .defineInRange("blueprintMillis", 500, 10, 5000);
        SPEC = builder.build();
    }

    private CandBConfig() {
    }

    static int value(ForgeConfigSpec.IntValue value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }
}

package io.github.izakyl.folkways.core.shell.chiselsandbits;

import io.github.izakyl.folkways.core.base.ConfigBuilder;
import java.util.function.Supplier;

public abstract class CandBSettings {
    static final ConfigBuilder BUILDER = new ConfigBuilder();

    static final Supplier<Integer> DECODE_BYTES;
    static final Supplier<Integer> MATERIALS;
    static final Supplier<Integer> PROCESSING_MILLIS;
    static final Supplier<Integer> BLUEPRINT_READS;
    static final Supplier<Integer> BLUEPRINT_BYTES;
    static final Supplier<Integer> BLUEPRINT_MILLIS;

    static {
        DECODE_BYTES = BUILDER.comment("Maximum decompressed bytes in one schematic cell.")
            .defineInRange("decodeBytes", 1048576, 16384, 8388608);
        MATERIALS = BUILDER.comment("Maximum distinct bit materials in one schematic cell.")
            .defineInRange("materials", 256, 1, 4096);
        PROCESSING_MILLIS = BUILDER.comment("Maximum time spent decoding and counting one schematic cell, in milliseconds.")
            .defineInRange("processingMillis", 1000, 10, 5000);
        BLUEPRINT_READS = BUILDER.comment("Maximum voxel payload reads in one blueprint operation, excluding previously validated content.")
            .defineInRange("blueprintReads", 4096, 1, 65536);
        BLUEPRINT_BYTES = BUILDER.comment("Maximum cumulative decoded bytes in one blueprint operation, excluding previously validated content.")
            .defineInRange("blueprintBytes", 16777216, 16384, 67108864);
        BLUEPRINT_MILLIS = BUILDER.comment("Maximum synchronous voxel processing time in one blueprint operation, in milliseconds.")
            .defineInRange("blueprintMillis", 500, 10, 5000);
        BUILDER.finish();
    }

    CandBSettings() {
    }

    static int value(Supplier<Integer> value) {
        return BUILDER.read(value);
    }
}

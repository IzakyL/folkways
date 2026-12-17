package io.github.izakyl.folkways.hostilecamps;

import net.neoforged.neoforge.common.ModConfigSpec;

final class CampsConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    private static final ModConfigSpec.BooleanValue ENABLED = BUILDER.define("enabled", true);
    private static final ModConfigSpec.IntValue RESIDENTS = integer("minResidents", 4, 0);
    private static final ModConfigSpec.IntValue INTERVAL = integer("checkIntervalTicks", 200, 1);
    private static final ModConfigSpec.IntValue STAGE = integer("stageTicks", 48000, 1);
    private static final ModConfigSpec.IntValue MIN = integer("spawnDistanceMin", 64, 0);
    private static final ModConfigSpec.IntValue MAX = integer("spawnDistanceMax", 128, 0);
    private static final ModConfigSpec.IntValue CLAIM = integer("minClaimDistance", 48, 0);
    private static final ModConfigSpec.IntValue CAMPS = integer("campsPerColony", 1, 0);
    private static final ModConfigSpec.IntValue COOLDOWN = integer("cooldownTicks", 72000, 0);
    private static final ModConfigSpec.IntValue ATTEMPTS = integer("maxPendingAttempts", 10, 0);
    static final ModConfigSpec SPEC = BUILDER.build();

    private CampsConfig() {
    }

    record Settings(boolean enabled, int minResidents, int checkIntervalTicks, int stageTicks,
                    int spawnDistanceMin, int spawnDistanceMax, int minClaimDistance, int campsPerColony,
                    int cooldownTicks, int maxPendingAttempts) {
    }

    static Settings current() {
        return new Settings(read(ENABLED), read(RESIDENTS), read(INTERVAL), read(STAGE), read(MIN), read(MAX),
            read(CLAIM), read(CAMPS), read(COOLDOWN), read(ATTEMPTS));
    }

    private static ModConfigSpec.IntValue integer(String key, int value, int min) {
        return BUILDER.defineInRange(key, value, min, Integer.MAX_VALUE);
    }

    private static <T> T read(ModConfigSpec.ConfigValue<T> value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }
}

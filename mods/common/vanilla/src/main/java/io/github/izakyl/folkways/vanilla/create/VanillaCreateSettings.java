package io.github.izakyl.folkways.vanilla.create;

import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.base.ConfigBuilder;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

// The conductor's and courier's quick hands and their wind-ups.
public abstract class VanillaCreateSettings {

    static final String CONFIG = "folkways_vanilla-create-server.toml";

    static final ConfigBuilder BUILDER = new ConfigBuilder();

    private static final Predicate<Object> HASTE_STEP = FolkwaysConfig.HASTE_STEP;

    private static final Supplier<List<? extends Number>> CONDUCTING_HASTE;
    private static final Supplier<List<? extends Number>> DISPATCH_HASTE;
    private static final Supplier<Integer> DISPATCH_REACH_TICKS;

    static {
        BUILDER.push("perks");
        CONDUCTING_HASTE = BUILDER
            .comment("The conductor's quick hands, as a multiplier on the wind-up of boarding and the rest",
                "of the rail work. One entry per rank, below 1 for faster.")
            .<Number>defineList("conductingHaste", List.of(0.92D, 0.84D, 0.76D, 0.68D), () -> 1.0D, HASTE_STEP);
        DISPATCH_HASTE = BUILDER
            .comment("The courier's quick hands, as a multiplier on the wind-up of collecting a package.",
                "This ladder is deliberately shallower than the others: a courier's day is mostly walking,",
                "so a steep one would buy almost nothing. One entry per rank, below 1 for faster.")
            .<Number>defineList("dispatchHaste", List.of(0.92D, 0.85D, 0.78D, 0.72D), () -> 1.0D, HASTE_STEP);
        BUILDER.pop();

        BUILDER.push("labor");
        DISPATCH_REACH_TICKS = BUILDER
            .comment("Wind-up, in ticks, for a courier lifting a package off a port. Shorter than a",
                "hauler's reach by default, on the grounds that a port hands its package over ready to",
                "carry. The courier's quick hands scale it.")
            .defineInRange("dispatchReachTicks", 10, 0, 1_200);
        BUILDER.pop();
        BUILDER.finish();
    }

    VanillaCreateSettings() {
    }

    public static List<? extends Number> conductingHaste() {
        return BUILDER.read(CONDUCTING_HASTE);
    }

    public static List<? extends Number> dispatchHaste() {
        return BUILDER.read(DISPATCH_HASTE);
    }

    public static int dispatchReachTicks() {
        return BUILDER.read(DISPATCH_REACH_TICKS);
    }
}

package io.github.izakyl.folkways.core.shell.create;

import net.minecraftforge.common.ForgeConfigSpec;

// Timing for Create's seat controls.
public final class FolkwaysCreateConfig {

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    private static final ForgeConfigSpec.IntValue SEAT_TICKS;

    public static final ForgeConfigSpec SPEC;

    static {

        BUILDER.push("labor");
        SEAT_TICKS = BUILDER
            .comment("Ticks a resident spends settling into a seat, whether that is a rail carriage or a",
                "courier's post. The same value is both the wind-up planned for and the count the sitting",
                "body waits out, so the plan and the body agree on what sitting down costs.")
            .defineInRange("seatTicks", 8, 0, 200);
        BUILDER.pop();

        SPEC = BUILDER.build();
    }

    private FolkwaysCreateConfig() {
    }

    public static int seatTicks() {
        return read(SEAT_TICKS);
    }

    private static <T> T read(ForgeConfigSpec.ConfigValue<T> value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }
}

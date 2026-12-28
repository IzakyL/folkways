package io.github.izakyl.folkways.core.shell.create;

import io.github.izakyl.folkways.core.base.ConfigBuilder;
import java.util.function.Supplier;

// Timing for Create's seat controls.
public abstract class FolkwaysCreateSettings {

    static final ConfigBuilder BUILDER = new ConfigBuilder();

    private static final Supplier<Integer> SEAT_TICKS;

    static {
        BUILDER.push("labor");
        SEAT_TICKS = BUILDER
            .comment("Ticks a resident spends settling into a seat, whether that is a rail carriage or a",
                "courier's post. The same value is both the wind-up planned for and the count the sitting",
                "body waits out, so the plan and the body agree on what sitting down costs.")
            .defineInRange("seatTicks", 8, 0, 200);
        BUILDER.pop();
        BUILDER.finish();
    }

    FolkwaysCreateSettings() {
    }

    public static int seatTicks() {
        return BUILDER.read(SEAT_TICKS);
    }
}

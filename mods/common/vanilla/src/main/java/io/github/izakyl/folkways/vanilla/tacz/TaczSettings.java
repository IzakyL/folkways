package io.github.izakyl.folkways.vanilla.tacz;

import io.github.izakyl.folkways.core.base.ConfigBuilder;
import io.github.izakyl.folkways.core.base.persist.upgrade.NamespaceIds;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;

public abstract class TaczSettings {

    static final ConfigBuilder BUILDER = new ConfigBuilder();
    private static final Supplier<List<? extends String>> ALLOWED =
        BUILDER.comment(
        "Gun IDs residents may use. Empty allows compatible built-in guns;"
        + " special ammunition and unknown scripts stay unsupported.")
        .defineListAllowEmpty(
        "allowedGuns",
        List.<String>of(),
        () -> "tacz:m1911",
        value -> value instanceof String text && ResourceLocation.tryParse(text) != null);
    private static final Supplier<Double> RANGE =
        BUILDER.comment("Maximum firing distance. This does not change guard engagement"
        + " radius.")
        .defineInRange("rangeCap", 24D, 1D, 128D);
    private static final Supplier<List<? extends String>> GUN_RANGES =
        BUILDER.comment("Optional per-gun range caps, formatted as gun_id=blocks; bounded by"
        + " rangeCap.")
        .defineListAllowEmpty(
        "gunRangeCaps",
        List.of("tacz:m1911=16", "tacz:m870=12"),
        () -> "tacz:m1911=16",
        TaczSettings::rangeEntry);

    static {
        BUILDER.finish();
    }

    TaczSettings() {
    }

    private static boolean rangeEntry(Object value) {
        if (!(value instanceof String text)) {
            return false;
        }
        String[] parts = text.split("=", -1);
        if (parts.length != 2 || ResourceLocation.tryParse(parts[0]) == null) {
            return false;
        }
        try {
            double range = Double.parseDouble(parts[1]);
            return Double.isFinite(range) && range >= 1 && range <= 128;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    public static boolean allowed(ResourceLocation gun) {
        var allowed = BUILDER.read(ALLOWED);
        return allowed.isEmpty() ? gun.getNamespace().equals("tacz")
            : allowed.stream().map(NamespaceIds::config).anyMatch(gun.toString()::equals);
    }

    public static double rangeCap() {
        return BUILDER.read(RANGE);
    }

    public static double range(ResourceLocation gun) {
        for (String entry : BUILDER.read(GUN_RANGES)) {
            String[] parts = entry.split("=", -1);
            if (NamespaceIds.config(parts[0]).equals(gun.toString())) {
                return Math.min(rangeCap(), Double.parseDouble(parts[1]));
            }
        }
        return rangeCap();
    }
}

package io.github.izakyl.folkways.core.base;

import java.util.function.Supplier;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Shared declarations retain native config values through their Supplier interface. */
public final class ConfigBuilder extends ModConfigSpec.Builder {
    private ModConfigSpec spec;

    public void finish() {
        spec = build();
    }

    public ModConfigSpec spec() {
        return spec;
    }

    public <T> T read(Supplier<T> value) {
        return spec.isLoaded() ? value.get() : ((ModConfigSpec.ConfigValue<T>) value).getDefault();
    }

    public void save(Supplier<Boolean> value, boolean enabled) {
        ((ModConfigSpec.BooleanValue) value).set(enabled);
        spec.save();
    }
}

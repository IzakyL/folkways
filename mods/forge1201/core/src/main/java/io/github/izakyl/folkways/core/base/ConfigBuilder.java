package io.github.izakyl.folkways.core.base;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraftforge.common.ForgeConfigSpec;

/** Shared declarations retain native config values through their Supplier interface. */
public final class ConfigBuilder extends ForgeConfigSpec.Builder {
    private ForgeConfigSpec spec;

    @Override
    public ConfigBuilder comment(String comment) {
        super.comment(comment);
        return this;
    }

    @Override
    public ConfigBuilder comment(String... comments) {
        super.comment(comments);
        return this;
    }

    // Forge has no editor template for inserting another entry into a list.
    public <T> ForgeConfigSpec.ConfigValue<List<? extends T>> defineList(String path, List<? extends T> defaults,
            Supplier<T> template, Predicate<Object> validator) {
        return defineList(path, defaults, validator);
    }

    public <T> ForgeConfigSpec.ConfigValue<List<? extends T>> defineListAllowEmpty(String path, List<? extends T> defaults,
            Supplier<T> template, Predicate<Object> validator) {
        return defineListAllowEmpty(path, defaults, validator);
    }

    public void finish() {
        spec = build();
    }

    public ForgeConfigSpec spec() {
        return spec;
    }

    public <T> T read(Supplier<T> value) {
        return spec.isLoaded() ? value.get() : ((ForgeConfigSpec.ConfigValue<T>) value).getDefault();
    }

    public void save(Supplier<Boolean> value, boolean enabled) {
        ((ForgeConfigSpec.BooleanValue) value).set(enabled);
        spec.save();
    }
}

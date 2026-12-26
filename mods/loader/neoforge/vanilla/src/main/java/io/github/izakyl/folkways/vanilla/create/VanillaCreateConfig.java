package io.github.izakyl.folkways.vanilla.create;

import io.github.izakyl.folkways.core.base.persist.upgrade.ConfigRenames;
import java.util.List;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class VanillaCreateConfig extends VanillaCreateSettings {
    public static final ModConfigSpec SPEC = BUILDER.spec();

    private VanillaCreateConfig() {
    }

    public static void register(ModContainer container) {
        ConfigRenames.registerSplit("folkways_core-create-server.toml", CONFIG,
            List.of("perks.conductingHaste", "perks.dispatchHaste", "labor.dispatchReachTicks"));
        container.registerConfig(ModConfig.Type.SERVER, SPEC, CONFIG);
    }
}

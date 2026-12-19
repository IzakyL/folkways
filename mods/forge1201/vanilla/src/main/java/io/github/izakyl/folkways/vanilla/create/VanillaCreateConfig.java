package io.github.izakyl.folkways.vanilla.create;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

public final class VanillaCreateConfig extends VanillaCreateSettings {
    public static final ForgeConfigSpec SPEC = BUILDER.spec();

    private VanillaCreateConfig() {
    }

    public static void register(FMLJavaModLoadingContext container) {
        container.registerConfig(ModConfig.Type.SERVER, SPEC, CONFIG);
    }
}

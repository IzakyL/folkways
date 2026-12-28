package io.github.izakyl.folkways.core.shell.ae2;

import appeng.api.crafting.PatternDetailsHelper;
import java.util.function.Supplier;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

final class Ae2Bindings {
    private Ae2Bindings() {
    }

    static void install() {
        PatternDetailsHelper.registerDecoder(ColonyPattern.DECODER);
    }

    static Supplier<Item> pattern() {
        Item item = Registry.register(BuiltInRegistries.ITEM, new ResourceLocation("folkways_core", "network_pattern"),
            new Item(new Item.Properties().stacksTo(1)));
        return () -> item;
    }
}

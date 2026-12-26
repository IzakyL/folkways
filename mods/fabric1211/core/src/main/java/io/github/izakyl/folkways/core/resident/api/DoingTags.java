package io.github.izakyl.folkways.core.resident.api;

import net.fabricmc.fabric.api.tag.convention.v2.ConventionalItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

final class DoingTags {
    private DoingTags() {
    }

    static boolean food(Item item) {
        return item.builtInRegistryHolder().is(ConventionalItemTags.FOODS);
    }

    static String foods() {
        return label(ConventionalItemTags.FOODS);
    }

    static String label(TagKey<Item> tag) {
        return tag.location().toLanguageKey("tag.item");
    }
}

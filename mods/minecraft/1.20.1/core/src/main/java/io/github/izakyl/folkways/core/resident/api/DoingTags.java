package io.github.izakyl.folkways.core.resident.api;

import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

final class DoingTags {
    private DoingTags() {
    }

    static boolean food(Item item) {
        return item.isEdible();
    }

    static String foods() {
        return "tag.item.c.foods";
    }

    static String label(TagKey<Item> tag) {
        return tag.location().toLanguageKey("tag.item");
    }
}

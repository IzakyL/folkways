package io.github.izakyl.folkways.core.resident.api;

import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.common.Tags;

final class DoingTags {
    private DoingTags() {
    }

    static boolean food(Item item) {
        return item.builtInRegistryHolder().is(Tags.Items.FOODS);
    }

    static String foods() {
        return Tags.getTagTranslationKey(Tags.Items.FOODS);
    }

    static String label(TagKey<Item> tag) {
        return Tags.getTagTranslationKey(tag);
    }
}

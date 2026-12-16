package io.github.izakyl.folkways.core.front.engine.item;

import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.item.api.ItemQuery;
import io.github.izakyl.folkways.core.front.api.ui.FilterStacks;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class FilterStackCodec implements FilterStacks.Codec {

    @Override
    public Optional<ItemFilter> parse(ItemStack stack) {
        if (stack.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(ItemFilter.item(BuiltInRegistries.ITEM.getKey(stack.getItem())));
    }

    @Override
    public ItemStack of(ItemFilter filter) {
        // A query wears the first item it finds.
        if (filter.query()) {
            return ItemQuery.parse(filter.text()).flatMap(query -> query.items().stream().findFirst())
                .map(ItemStack::new)
                .orElse(ItemStack.EMPTY);
        }
        if (filter.tag()) {
            return BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, filter.id()))
                .flatMap(tag -> tag.stream().findFirst())
                .map(ItemStack::new)
                .orElse(ItemStack.EMPTY);
        }
        return BuiltInRegistries.ITEM.getOptional(filter.id())
            .filter(item -> item != Items.AIR)
            .map(ItemStack::new)
            .orElse(ItemStack.EMPTY);
    }
}

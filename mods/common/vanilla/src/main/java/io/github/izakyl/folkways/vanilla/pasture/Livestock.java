package io.github.izakyl.folkways.vanilla.pasture;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

record Livestock(ResourceLocation type, ItemSpec feed, Optional<ItemSpec> lays) {

    // From 1.21.5 a hen's climate colours its egg, and the game tags them all. Earlier games have no such tag.
    private static final ItemSpec EGGS = ItemSpec.anyOf(List.of(ItemSpec.of(Items.EGG),
        ItemSpec.of(TagKey.create(Registries.ITEM, PlatformIds.vanilla("eggs")))));

    static final Livestock COW = of(EntityType.COW, Items.WHEAT);

    static final List<Livestock> ALL = List.of(
        COW,
        of(EntityType.SHEEP, Items.WHEAT),
        of(EntityType.PIG, Items.CARROT),
        of(EntityType.CHICKEN, Items.WHEAT_SEEDS, EGGS),
        // Kept to draw carts: residents do not tame them, so a pen starts from horses a player tamed; foals bred here
        // are born tame.
        of(EntityType.HORSE, Items.GOLDEN_CARROT));

    static Optional<Livestock> named(ResourceLocation type) {
        for (Livestock kind : ALL) {
            if (kind.type.equals(type)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }

    static List<ResourceLocation> types() {
        return ALL.stream().map(Livestock::type).toList();
    }

    private static Livestock of(EntityType<?> type, Item feed) {
        return new Livestock(BuiltInRegistries.ENTITY_TYPE.getKey(type),
            ItemSpec.of(BuiltInRegistries.ITEM.getKey(feed)), Optional.empty());
    }

    private static Livestock of(EntityType<?> type, Item feed, ItemSpec lays) {
        return new Livestock(BuiltInRegistries.ENTITY_TYPE.getKey(type),
            ItemSpec.of(BuiltInRegistries.ITEM.getKey(feed)), Optional.of(lays));
    }
}

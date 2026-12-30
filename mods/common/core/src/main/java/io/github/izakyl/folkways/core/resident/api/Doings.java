package io.github.izakyl.folkways.core.resident.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public final class Doings {

    public static final ResourceLocation WALKING = named("walking");

    public static final ResourceLocation WORKING = named("working");

    public static final ResourceLocation OPERATING = named("operating");

    public static final ResourceLocation WAITING = named("waiting");

    // No body is ever set to this: it is what a card shows for a body that is up to nothing.
    public static final ResourceLocation IDLE = named("idle");

    public static final ResourceLocation PICKING_UP = named("picking_up");
    public static final ResourceLocation FETCHING = named("fetching");
    public static final ResourceLocation STOWING = named("stowing");

    /** On the way somewhere with a load in both arms. */
    public static final ResourceLocation CARRYING = named("carrying");

    private Doings() {
    }

    public static Optional<String> about(ItemSpec goods) {
        if (goods.anyOf().size() > 1) {
            Set<Item> members = Goods.members(goods);
            return Optional.of(!members.isEmpty()
                && members.stream().allMatch(DoingTags::food)
                ? DoingTags.foods() : "folkways.goods.any");
        }
        ItemSpec one = goods.anyOf().isEmpty() ? goods : goods.anyOf().iterator().next();
        return one.item()
            .map(id -> BuiltInRegistries.ITEM.get(id).getDescriptionId())
            .or(() -> one.tag().map(DoingTags::label));
    }

    public static Optional<String> about(Block block) {
        return block == Blocks.AIR ? Optional.empty() : Optional.of(block.getDescriptionId());
    }

    /** An icon for the goods: an item or tag representative; alternatives wait until an item is chosen. */
    public static Optional<ResourceLocation> item(ItemSpec goods) {
        if (goods.anyOf().size() > 1) {
            return Optional.empty();
        }
        ItemSpec one = goods.anyOf().isEmpty() ? goods : goods.anyOf().iterator().next();
        return one.item().or(() -> one.tag()
            .flatMap(tag -> BuiltInRegistries.ITEM.getTag(tag))
            .flatMap(members -> members.stream().findFirst())
            .flatMap(member -> member.unwrapKey())
            .map(key -> key.location()));
    }

    public static Optional<ResourceLocation> item(Block block) {
        Item item = block.asItem();
        return item == Items.AIR ? Optional.empty() : Optional.of(BuiltInRegistries.ITEM.getKey(item));
    }

    private static ResourceLocation named(String path) {
        return PlatformIds.of("folkways_core", path);
    }
}

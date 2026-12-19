package io.github.izakyl.folkways.core.front.engine.item;

import io.github.izakyl.folkways.core.base.PlatformIds;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;

public final class FabricBook {
    private FabricBook() {
    }

    public static void register() {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, ColonyBookItem.id());
        Item.Properties properties = new Item.Properties().stacksTo(1).fireResistant();
        ColonyBookItem book = new ColonyBookItem(properties);
        BookProperties.register(key, book);
        var tools = ResourceKey.create(Registries.CREATIVE_MODE_TAB, PlatformIds.of("minecraft", "tools_and_utilities"));
        ItemGroupEvents.modifyEntriesEvent(tools).register(entries -> entries.accept(book));

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (player.isSpectator() || !stack.is(book)) {
                return InteractionResult.PASS;
            }
            return book.onItemUseFirst(stack, new UseOnContext(player, hand, hit));
        });
    }
}

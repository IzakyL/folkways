package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.base.PlatformIds;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.ItemAbilities;

final class CastLineDrawing {
    private CastLineDrawing() {
    }

    static void install(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ResourceLocation cast = PlatformIds.vanilla("cast");
            var original = ItemProperties.getProperty(new ItemStack(Items.FISHING_ROD), cast);
            ItemProperties.register(Items.FISHING_ROD, cast, (stack, level, owner, seed) ->
                owner instanceof ResidentEntity resident && stack == resident.getMainHandItem()
                    && resident.castLine().isPresent() ? 1.0F : original.call(stack, level, owner, seed));
        });
    }

    static boolean canCast(ItemStack stack) {
        return stack.canPerformAction(ItemAbilities.FISHING_ROD_CAST);
    }
}

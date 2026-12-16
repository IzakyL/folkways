package io.github.izakyl.folkways.vanilla.cookery;

import io.github.izakyl.folkways.core.world.api.Keepouts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

final class KitchenFootings {
    private static final TagKey<Block> APPLIANCES = TagKey.create(Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "kitchen/appliance_tops"));

    private KitchenFootings() {
    }

    // Like dining tables, appliances are approachable from the ground but their tops are not destinations.
    static void install() {
        Keepouts.install(KitchenFootings.class, (level, x, y, z) -> {
            BlockPos floor = new BlockPos(x, y - 1, z);
            return level.isLoaded(floor) && level.getBlockState(floor).is(APPLIANCES);
        });
    }
}

package io.github.izakyl.folkways.core.work.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.SpecialPlantable;

final class SchematicPlants {
    static final Item SHORT_GRASS = Items.SHORT_GRASS;

    private SchematicPlants() {
    }

    /** True when a plant owns placement, even if it refuses this location. */
    static boolean place(ServerLevel level, BlockPos pos, BlockState state, ItemStack stack) {
        if (!(state.getBlock() instanceof SpecialPlantable plantable)) {
            return false;
        }
        if (plantable.canPlacePlantAtPosition(stack, level, pos, null)) {
            plantable.spawnPlantAtPosition(stack, level, pos, null);
        }
        return true;
    }
}

package io.github.izakyl.folkways.core.work.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.IPlantable;

final class SchematicPlants {
    static final Item SHORT_GRASS = Items.GRASS;

    private SchematicPlants() {
    }

    static boolean place(ServerLevel level, BlockPos pos, BlockState state, ItemStack stack) {
        if (!(state.getBlock() instanceof IPlantable plantable)) {
            return false;
        }
        BlockState plant = plantable.getPlant(level, pos);
        if (plant.is(state.getBlock())) {
            plant = state;
        }
        if (plant.canSurvive(level, pos)) {
            level.setBlockAndUpdate(pos, plant);
        }
        return true;
    }
}

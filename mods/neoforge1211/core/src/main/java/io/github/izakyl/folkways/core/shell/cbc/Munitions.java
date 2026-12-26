package io.github.izakyl.folkways.core.shell.cbc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import rbasamoyai.createbigcannons.index.CBCDataComponents;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonMunitionBlock;

final class Munitions {
    private Munitions() {
    }

    static ItemStack extract(Level level, BigCannonMunitionBlock block, StructureBlockInfo info) {
        return block.getExtractedItem(info, level.registryAccess());
    }

    static StructureBlockInfo load(Level level, BigCannonMunitionBlock block, ItemStack stack,
            BlockPos pos, Direction direction) {
        return block.getHandloadingInfo(stack, pos, direction, level.registryAccess());
    }

    static ResourceLocation power() {
        return BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(CBCDataComponents.POWER);
    }
}

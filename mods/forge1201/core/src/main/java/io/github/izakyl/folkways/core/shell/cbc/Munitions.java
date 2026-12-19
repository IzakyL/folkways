package io.github.izakyl.folkways.core.shell.cbc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonMunitionBlock;

final class Munitions {
    private Munitions() {
    }

    static ItemStack extract(Level level, BigCannonMunitionBlock block, StructureBlockInfo info) {
        return block.getExtractedItem(info);
    }

    static StructureBlockInfo load(Level level, BigCannonMunitionBlock block, ItemStack stack,
            BlockPos pos, Direction direction) {
        return block.getHandloadingInfo(stack, pos, direction);
    }

    static ResourceLocation power() {
        return new ResourceLocation("createbigcannons", "power");
    }
}

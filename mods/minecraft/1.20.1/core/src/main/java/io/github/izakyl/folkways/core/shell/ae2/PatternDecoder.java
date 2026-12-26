package io.github.izakyl.folkways.core.shell.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.IPatternDetailsDecoder;
import appeng.api.stacks.AEItemKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

interface PatternDecoder extends IPatternDetailsDecoder {

    @Override
    default IPatternDetails decodePattern(ItemStack stack, Level level, boolean autoCrafting) {
        return isEncodedPattern(stack) ? decodePattern(AEItemKey.of(stack), level) : null;
    }
}

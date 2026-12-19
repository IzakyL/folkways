package io.github.izakyl.folkways.core.shell.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

final class Ae2Keys {
    private Ae2Keys() {
    }

    static String definition(IPatternDetails pattern, NetworkPort port) {
        return pattern.getDefinition().toTag().toString();
    }

    static AEKey read(RegistryAccess registries, CompoundTag data) {
        return AEKey.fromTagGeneric(data);
    }

    static boolean isColonyPattern(AEItemKey key) {
        return key.getItem() == Ae2Integration.NETWORK_PATTERN.get();
    }

    static AEItemKey pattern(CompoundTag data) {
        ItemStack stack = new ItemStack(Ae2Integration.NETWORK_PATTERN.get());
        stack.setTag(data);
        return AEItemKey.of(stack);
    }

    static CompoundTag patternData(AEItemKey key) {
        return key.copyTag();
    }
}

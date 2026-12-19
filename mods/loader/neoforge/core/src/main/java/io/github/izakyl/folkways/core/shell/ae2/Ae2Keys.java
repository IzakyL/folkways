package io.github.izakyl.folkways.core.shell.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

final class Ae2Keys {
    private Ae2Keys() {
    }

    static String definition(IPatternDetails pattern, NetworkPort port) {
        return pattern.getDefinition().toTag(port.node().getLevel().registryAccess()).toString();
    }

    static AEKey read(RegistryAccess registries, CompoundTag data) {
        return AEKey.fromTagGeneric(registries, data);
    }

    static boolean isColonyPattern(AEItemKey key) {
        return key.is(Ae2Integration.NETWORK_PATTERN.get());
    }

    static AEItemKey pattern(CompoundTag data) {
        ItemStack stack = new ItemStack(Ae2Integration.NETWORK_PATTERN.get());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return AEItemKey.of(stack);
    }

    static CompoundTag patternData(AEItemKey key) {
        return key.get(DataComponents.CUSTOM_DATA).copyTag();
    }
}

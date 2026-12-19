package io.github.izakyl.folkways.core.shell.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKey;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;

final class Ae2Keys {
    private Ae2Keys() {
    }

    static String definition(IPatternDetails pattern, NetworkPort port) {
        return pattern.getDefinition().toTag(port.node().getLevel().registryAccess()).toString();
    }

    static AEKey read(RegistryAccess registries, CompoundTag data) {
        return AEKey.fromTagGeneric(registries, data);
    }
}

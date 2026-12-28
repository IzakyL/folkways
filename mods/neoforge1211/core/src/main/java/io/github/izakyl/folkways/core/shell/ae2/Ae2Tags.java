package io.github.izakyl.folkways.core.shell.ae2;

import appeng.api.stacks.AEKey;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;

final class Ae2Tags {
    private Ae2Tags() {
    }

    static String definition(AEKey key, RegistryAccess registries) {
        return key.toTag(registries).toString();
    }

    static AEKey read(RegistryAccess registries, CompoundTag data) {
        return AEKey.fromTagGeneric(registries, data);
    }
}

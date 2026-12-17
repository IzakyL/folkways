package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedbackpacks.api.CapabilityBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;

final class Backpacks {
    private Backpacks() {
    }

    static IBackpackWrapper of(ItemStack stack) {
        return stack.getCapability(CapabilityBackpackWrapper.getCapabilityInstance())
            .resolve().orElseGet(() -> new BackpackWrapper(stack));
    }
}

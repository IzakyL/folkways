package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.RecordItem;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.common.BackpackWrapperLookup;

final class FabricBackpack {
    private FabricBackpack() {
    }

    static IBackpackWrapper of(ItemStack stack) {
        return BackpackWrapperLookup.get(stack)
            .resolve().orElseGet(() -> new BackpackWrapper(stack));
    }

    static boolean disc(ResourceLocation item) {
        return BuiltInRegistries.ITEM.get(item) instanceof RecordItem;
    }
}

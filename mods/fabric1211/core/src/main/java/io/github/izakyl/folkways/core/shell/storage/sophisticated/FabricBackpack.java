package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;

final class FabricBackpack {
    private FabricBackpack() {
    }

    static IBackpackWrapper of(ItemStack stack) {
        return BackpackWrapper.fromStack(stack);
    }

    static boolean disc(ResourceLocation item) {
        return BuiltInRegistries.ITEM.get(item).getDefaultInstance().has(DataComponents.JUKEBOX_PLAYABLE);
    }
}

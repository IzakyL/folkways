package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;
import net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem;

final class BackpackUpgrades {
    private BackpackUpgrades() {
    }

    static boolean canRemove(IUpgradeItem<?> item, IBackpackWrapper wrapper) {
        return item.canRemoveUpgradeFrom(wrapper, false).isSuccessful();
    }

    static boolean canAdd(IUpgradeItem<?> item, IBackpackWrapper wrapper, ItemStack stack) {
        return item.canAddUpgradeTo(wrapper, stack, true, false).isSuccessful();
    }
}

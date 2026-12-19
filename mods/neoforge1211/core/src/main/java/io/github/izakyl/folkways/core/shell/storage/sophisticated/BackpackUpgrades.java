package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import io.github.izakyl.folkways.core.resident.api.KitProvider;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;
import net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.JukeboxUpgradeWrapper;

abstract class BackpackUpgrades implements KitProvider {
    @Override
    public Optional<IItemHandler> children(ItemStack root, List<Integer> path) {
        if (!BackpackKits.backpack(BuiltInRegistries.ITEM.getKey(root.getItem()))) {
            return Optional.empty();
        }
        var wrapper = BackpackKits.wrapper(root);
        if (path.size() == 1) {
            var upgrade = wrapper.getUpgradeHandler().getSlotWrappers().get(path.get(0));
            return upgrade instanceof JukeboxUpgradeWrapper jukebox ? Optional.of(jukebox.getDiscInventory())
                : Optional.empty();
        }
        if (!path.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(checkedSlots(root, wrapper));
    }

    interface Slots extends IItemHandler {
    }

    abstract Slots checkedSlots(ItemStack root, IBackpackWrapper wrapper);

    static boolean canRemove(IUpgradeItem<?> item, IBackpackWrapper wrapper) {
        return item.canRemoveUpgradeFrom(wrapper, false).successful();
    }

    static boolean canAdd(IUpgradeItem<?> item, IBackpackWrapper wrapper, ItemStack stack) {
        return item.canAddUpgradeTo(wrapper, stack, true, false).successful();
    }
}

package io.github.izakyl.folkways.vanilla.toms;

import com.tom.storagemod.gui.AbstractStorageTerminalScreen;
import com.tom.storagemod.gui.StorageTerminalMenu;
import com.tom.storagemod.util.StoredItemStack;
import io.github.izakyl.folkways.core.shell.toms.TomsIntegration;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

final class TerminalGrid {
    final AbstractStorageTerminalScreen<?> terminal;
    final StorageTerminalMenu menu;

    private TerminalGrid(AbstractStorageTerminalScreen<?> terminal, StorageTerminalMenu menu) {
        this.terminal = terminal;
        this.menu = menu;
    }

    static boolean initialize(Screen candidate) {
        if (!(candidate instanceof AbstractStorageTerminalScreen<?> screen)
                || !TomsIntegration.terminal(screen.getMenu())
                || !((Object) screen.getMenu() instanceof StorageTerminalMenu shown)) {
            return false;
        }
        TomsOrdersClient.initialize(new TerminalGrid(screen, shown));
        return true;
    }

    StoredItemStack entry(Item item) {
        return new StoredItemStack(new ItemStack(item), 0);
    }

    @Nullable
    StorageTerminalMenu.SlotStorage slotAt(double x, double y) {
        for (StorageTerminalMenu.SlotStorage slot : TomsIntegration.slots(menu)) {
            int left = TerminalEvents.left(terminal) + slot.xDisplayPosition;
            int top = TerminalEvents.top(terminal) + slot.yDisplayPosition;
            if (x >= left - 1 && y >= top - 1 && x < left + 17 && y < top + 17) {
                return slot;
            }
        }
        return null;
    }
}

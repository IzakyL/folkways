package io.github.izakyl.folkways.vanilla.toms;

import com.tom.storagemod.inventory.TerminalItemStack;
import com.tom.storagemod.menu.StorageTerminalMenu;
import com.tom.storagemod.screen.AbstractStorageTerminalScreen;
import io.github.izakyl.folkways.core.shell.toms.TomsIntegration;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import org.jetbrains.annotations.Nullable;

final class TerminalGrid {
    final AbstractStorageTerminalScreen<?> terminal;
    final StorageTerminalMenu menu;

    private TerminalGrid(AbstractStorageTerminalScreen<?> terminal, StorageTerminalMenu menu) {
        this.terminal = terminal;
        this.menu = menu;
    }

    static void install() {
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Init.Post.class, event ->
            initialize(event.getScreen()));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Pre.class, event ->
            TomsOrdersClient.beforeRender(event.getScreen(), event.getMouseX(), event.getMouseY()));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, event ->
            TomsOrdersClient.afterRender(event.getScreen(), event.getGuiGraphics(),
                event.getMouseX(), event.getMouseY(), event.getPartialTick()));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.MouseButtonPressed.Pre.class, event ->
            TomsOrdersClient.pressed(event.getScreen(), event.getMouseX(), event.getMouseY(),
                event.getButton(), () -> event.setCanceled(true)));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, event ->
            TomsOrdersClient.mixIn());
        NeoForge.EVENT_BUS.addListener(ItemTooltipEvent.class, event ->
            TomsOrdersClient.tooltip(event.getItemStack(), event.getToolTip()));
    }

    private static void initialize(Screen candidate) {
        if (!(candidate instanceof AbstractStorageTerminalScreen<?> screen)
                || !TomsIntegration.terminal(screen.getMenu())
                || !(screen.getMenu() instanceof StorageTerminalMenu shown)) {
            return;
        }
        TomsOrdersClient.initialize(new TerminalGrid(screen, shown));
    }

    TerminalItemStack entry(Item item) {
        return new TerminalItemStack(new ItemStack(item), 0);
    }

    @Nullable
    StorageTerminalMenu.SlotStorage slotAt(double x, double y) {
        for (StorageTerminalMenu.SlotStorage slot : menu.storageSlotList) {
            int left = terminal.getGuiLeft() + slot.xDisplayPosition;
            int top = terminal.getGuiTop() + slot.yDisplayPosition;
            if (x >= left - 1 && y >= top - 1 && x < left + 17 && y < top + 17) {
                return slot;
            }
        }
        return null;
    }
}

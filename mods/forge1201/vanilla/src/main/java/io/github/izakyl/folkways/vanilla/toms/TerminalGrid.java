package io.github.izakyl.folkways.vanilla.toms;

import com.tom.storagemod.gui.AbstractStorageTerminalScreen;
import com.tom.storagemod.gui.StorageTerminalMenu;
import com.tom.storagemod.util.StoredItemStack;
import io.github.izakyl.folkways.core.shell.toms.TomsIntegration;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import org.jetbrains.annotations.Nullable;

final class TerminalGrid {
    final AbstractStorageTerminalScreen<?> terminal;
    final StorageTerminalMenu menu;

    private TerminalGrid(AbstractStorageTerminalScreen<?> terminal, StorageTerminalMenu menu) {
        this.terminal = terminal;
        this.menu = menu;
    }

    static void install() {
        MinecraftForge.EVENT_BUS.addListener((ScreenEvent.Init.Post event) ->
            initialize(event.getScreen()));
        MinecraftForge.EVENT_BUS.addListener((ScreenEvent.Render.Pre event) ->
            TomsOrdersClient.beforeRender(event.getScreen(), event.getMouseX(), event.getMouseY()));
        MinecraftForge.EVENT_BUS.addListener((ScreenEvent.Render.Post event) ->
            TomsOrdersClient.afterRender(event.getScreen(), event.getGuiGraphics(),
                event.getMouseX(), event.getMouseY(), event.getPartialTick()));
        MinecraftForge.EVENT_BUS.addListener((ScreenEvent.MouseButtonPressed.Pre event) ->
            TomsOrdersClient.pressed(event.getScreen(), event.getMouseX(), event.getMouseY(),
                event.getButton(), () -> event.setCanceled(true)));
        MinecraftForge.EVENT_BUS.addListener((ClientTickEvent event) -> {
            if (event.phase == net.minecraftforge.event.TickEvent.Phase.START) {
                TomsOrdersClient.mixIn();
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ItemTooltipEvent event) ->
            TomsOrdersClient.tooltip(event.getItemStack(), event.getToolTip()));
    }

    private static void initialize(Screen candidate) {
        if (!(candidate instanceof AbstractStorageTerminalScreen<?> screen)
                || !TomsIntegration.terminal(screen.getMenu())
                || !((Object) screen.getMenu() instanceof StorageTerminalMenu shown)) {
            return;
        }
        TomsOrdersClient.initialize(new TerminalGrid(screen, shown));
    }

    StoredItemStack entry(Item item) {
        return new StoredItemStack(new ItemStack(item), 0);
    }

    @Nullable
    StorageTerminalMenu.SlotStorage slotAt(double x, double y) {
        for (StorageTerminalMenu.SlotStorage slot : ((io.github.izakyl.folkways.core.shell.mixin.toms.TomsMenuAccessor) menu).folkways$slots()) {
            int left = terminal.getGuiLeft() + slot.xDisplayPosition;
            int top = terminal.getGuiTop() + slot.yDisplayPosition;
            if (x >= left - 1 && y >= top - 1 && x < left + 17 && y < top + 17) {
                return slot;
            }
        }
        return null;
    }
}

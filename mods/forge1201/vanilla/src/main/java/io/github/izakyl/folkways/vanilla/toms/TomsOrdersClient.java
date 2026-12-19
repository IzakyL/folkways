package io.github.izakyl.folkways.vanilla.toms;

import com.tom.storagemod.util.StoredItemStack;
import com.tom.storagemod.gui.StorageTerminalMenu;
import com.tom.storagemod.gui.AbstractStorageTerminalScreen;
import io.github.izakyl.folkways.core.shell.toms.TomsIntegration;
import io.github.izakyl.folkways.core.shell.toms.TomsTerminalScreens;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * Ordering from the colony on a Tom's terminal that is a colony store. Two buttons join the terminal's own column on
 * its left: one mixes the goods the colony can make into the item grid, at count 0 where the network holds none, and
 * one opens this network's requests. Left- or middle-clicking such a count-0 entry asks how many to order; every other
 * click is the terminal's own.
 */
@OnlyIn(Dist.CLIENT)
final class TomsOrdersClient {

    static final String KEY = "folkways.toms.orders";

    private static final int BUTTON = 18;

    // The player's choice, kept while the game runs, as Tom's keeps its own buttons' state.
    private static boolean showMade;

    @Nullable
    private static AbstractStorageTerminalScreen<?> terminal;
    @Nullable
    private static StorageTerminalMenu menu;
    private static boolean open;
    private static Set<Item> made = Set.of();
    // The count-0 entries put into the terminal's client list, and the list they went into; Tom's replaces the list
    // whenever the network changes, so they go in again then.
    private static final Set<StoredItemStack> added = Collections.newSetFromMap(new IdentityHashMap<>());
    @Nullable
    private static List<StoredItemStack> addedTo;
    private static boolean stale;
    @Nullable
    private static TomsLook.IconButton toggle;
    @Nullable
    private static TomsLook.IconButton requests;
    @Nullable
    private static Item hovered;
    private static boolean rendering;

    private TomsOrdersClient() {
    }

    static void install() {
        MinecraftForge.EVENT_BUS.addListener(TomsOrdersClient::screenInit);
        MinecraftForge.EVENT_BUS.addListener(TomsOrdersClient::beforeRender);
        MinecraftForge.EVENT_BUS.addListener(TomsOrdersClient::afterRender);
        MinecraftForge.EVENT_BUS.addListener(TomsOrdersClient::pressed);
        MinecraftForge.EVENT_BUS.addListener((ClientTickEvent event) -> { if (event.phase == net.minecraftforge.event.TickEvent.Phase.START) mixIn(); });
        MinecraftForge.EVENT_BUS.addListener(TomsOrdersClient::tooltip);
    }

    static void ask(TomsOrderNetwork.Action action) {
        ask(action, "", 0);
    }

    static void ask(TomsOrderNetwork.Action action, String item, int count) {
        PacketDistributor.sendToServer(new TomsOrderNetwork.Ask(action, item, count));
    }

    private static void screenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof AbstractStorageTerminalScreen<?> screen)
                || !TomsIntegration.terminal(screen.getMenu())
                || !((Object) screen.getMenu() instanceof StorageTerminalMenu shown)) {
            return;
        }
        terminal = screen;
        // Coming back from an order window initialises the same terminal again; a new menu is a new terminal.
        if (shown != menu) {
            menu = shown;
            open = false;
            made = Set.of();
            added.clear();
            addedTo = null;
            stale = false;
            ask(TomsOrderNetwork.Action.PEEK);
        }
        toggle = new TomsLook.IconButton(Component.translatable(KEY + ".show"),
            () -> TomsLook.sprite(showMade ? "made_on" : "made_off"),
            () -> Component.translatable(KEY + (showMade ? ".show.on" : ".show.off")), button -> {
                showMade = !showMade;
                stale = true;
                if (showMade) {
                    ask(TomsOrderNetwork.Action.CATALOG);
                }
            });
        requests = new TomsLook.IconButton(Component.translatable(KEY + ".title"), () -> TomsLook.sprite("requests"),
            () -> Component.translatable(KEY + ".here"),
            button -> Minecraft.getInstance().setScreen(new TomsRequestsScreen(screen)));
        attach(screen);
    }

    // Tom's builds its widgets again on its own (tall mode, its first packet) without telling anyone, so the buttons
    // are put back among the screen's listeners and placed under its column each frame.
    @SuppressWarnings("unchecked")
    private static void attach(AbstractStorageTerminalScreen<?> screen) {
        var listeners = (List<GuiEventListener>) screen.children();
        int column = Integer.MAX_VALUE;
        int below = screen.getGuiTop() + 5 - BUTTON;
        for (GuiEventListener listener : listeners) {
            if (listener instanceof AbstractWidget widget && widget != toggle && widget != requests && widget.visible
                    && widget.getWidth() == 16 && widget.getHeight() == 16 && widget.getX() < screen.getGuiLeft()) {
                if (widget.getX() < column) {
                    column = widget.getX();
                    below = widget.getY();
                } else if (widget.getX() == column) {
                    below = Math.max(below, widget.getY());
                }
            }
        }
        if (column == Integer.MAX_VALUE) {
            column = screen.getGuiLeft() - BUTTON;
        }
        int y = below + BUTTON;
        for (TomsLook.IconButton button : buttons()) {
            if (y + BUTTON > screen.getGuiTop() + screen.getYSize()) {
                column -= BUTTON;
                y = screen.getGuiTop() + 5;
            }
            button.setPosition(column, y);
            button.visible = open;
            y += BUTTON;
            if (!listeners.contains(button)) {
                listeners.add(button);
            }
        }
    }

    private static List<TomsLook.IconButton> buttons() {
        List<TomsLook.IconButton> buttons = new ArrayList<>(2);
        if (toggle != null) {
            buttons.add(toggle);
        }
        if (requests != null) {
            buttons.add(requests);
        }
        return buttons;
    }

    private static void beforeRender(ScreenEvent.Render.Pre event) {
        if (terminal == null || event.getScreen() != terminal) {
            return;
        }
        attach(terminal);
        hovered = null;
        if (open && showMade && menu != null && menu.getCarried().isEmpty()) {
            var slot = slotAt(event.getMouseX(), event.getMouseY());
            if (slot != null && slot.stack != null && slot.stack.getQuantity() == 0
                    && made.contains(slot.stack.getStack().getItem())) {
                hovered = slot.stack.getStack().getItem();
            }
        }
        rendering = true;
    }

    private static void afterRender(ScreenEvent.Render.Post event) {
        rendering = false;
        if (event.getScreen() != terminal) {
            return;
        }
        var graphics = event.getGuiGraphics();
        for (TomsLook.IconButton button : buttons()) {
            if (button.visible) {
                button.render(graphics, event.getMouseX(), event.getMouseY(), event.getPartialTick());
            }
        }
        graphics.pose().pushPose();
        graphics.pose().translate(0f, 0f, 400f);
        for (TomsLook.IconButton button : buttons()) {
            button.renderHint(graphics, event.getMouseX(), event.getMouseY());
        }
        graphics.pose().popPose();
    }

    // The terminal answers clicks on its grid itself, so ours are taken first: the buttons, and a left or middle click
    // on a count-0 entry the colony can make while nothing is carried. Anything else goes on to the terminal.
    private static void pressed(ScreenEvent.MouseButtonPressed.Pre event) {
        if (terminal == null || event.getScreen() != terminal || !open) {
            return;
        }
        double x = event.getMouseX();
        double y = event.getMouseY();
        for (TomsLook.IconButton button : buttons()) {
            if (event.getButton() == 0 && button.visible && button.isMouseOver(x, y)) {
                button.playDownSound(Minecraft.getInstance().getSoundManager());
                button.onPress();
                event.setCanceled(true);
                return;
            }
        }
        if (!showMade || event.getButton() != 0 && event.getButton() != 2 || menu == null
                || !menu.getCarried().isEmpty()) {
            return;
        }
        var slot = slotAt(x, y);
        if (slot == null || slot.stack == null || slot.stack.getQuantity() != 0
                || !made.contains(slot.stack.getStack().getItem())) {
            return;
        }
        event.setCanceled(true);
        TomsOrderScreen.open(terminal, slot.stack.getStack().getItem());
    }

    @Nullable
    private static StorageTerminalMenu.SlotStorage slotAt(double x, double y) {
        if (terminal == null || menu == null) {
            return null;
        }
        for (StorageTerminalMenu.SlotStorage slot : ((io.github.izakyl.folkways.core.shell.mixin.toms.TomsMenuAccessor) menu).folkways$slots()) {
            int left = terminal.getGuiLeft() + slot.xDisplayPosition;
            int top = terminal.getGuiTop() + slot.yDisplayPosition;
            if (x >= left - 1 && y >= top - 1 && x < left + 17 && y < top + 17) {
                return slot;
            }
        }
        return null;
    }

    // Before the terminal's own tick filters and sorts its list, after the packets that may have replaced it.
    private static void mixIn() {
        if (terminal == null || menu == null || Minecraft.getInstance().screen != terminal) {
            return;
        }
        List<StoredItemStack> list = menu.itemListClient;
        if (list == addedTo && !stale) {
            return;
        }
        if (list == addedTo) {
            list.removeIf(added::contains);
        }
        added.clear();
        if (open && showMade) {
            Set<Item> held = list.stream().map(entry -> entry.getStack().getItem()).collect(Collectors.toSet());
            List<StoredItemStack> entries = new ArrayList<>();
            for (Item item : made) {
                if (!held.contains(item)) {
                    entries.add(new StoredItemStack(new ItemStack(item), 0));
                }
            }
            added.addAll(entries);
            list.addAll(entries);
        }
        addedTo = list;
        stale = false;
        TomsTerminalScreens.relist(terminal);
    }

    private static void tooltip(ItemTooltipEvent event) {
        if (rendering && hovered != null && event.getItemStack().is(hovered)) {
            event.getToolTip().add(Component.translatable(KEY + ".can_make").withStyle(ChatFormatting.YELLOW));
        }
    }

    static void heard(TomsOrderNetwork.Board board) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.screen != null && minecraft.screen == terminal) {
            switch (board.answering()) {
                case PEEK -> {
                    open = board.open();
                    stale = true;
                    if (open && showMade) {
                        ask(TomsOrderNetwork.Action.CATALOG);
                    }
                }
                case CATALOG -> {
                    open = board.open();
                    made = board.offers().stream().filter(TomsOrders.Offer::made)
                        .map(offer -> BuiltInRegistries.ITEM.get(offer.item()))
                        .collect(Collectors.toCollection(HashSet::new));
                    stale = true;
                }
                default -> {
                }
            }
        }
        if (minecraft.screen instanceof TomsOrderScreen order) {
            order.heard(board);
        } else if (minecraft.screen instanceof TomsRequestsScreen list) {
            list.heard(board);
        }
    }
}

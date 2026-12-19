package io.github.izakyl.folkways.core.card.client;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.client.DockCards;
import io.github.izakyl.folkways.core.front.client.Overhead;
import io.github.izakyl.folkways.core.front.ui.screen.Desk;
import io.github.izakyl.folkways.core.front.ui.screen.LonePanels;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * A facility's card in a window of its own over the game, the facility's name in its caption, opened when the server
 * asks ({@code CardOpen}) or from another card. While it is open the client watches the card, so the server keeps its
 * status coming; it closes back to the screen it was opened over. Over the view from above it closes to no screen at
 * all and lets the view put its own back, as the book's panel does, so one Escape closes the card and only the next
 * one leaves the view.
 */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CardWindow {
    static final String ID = "folkways_card";
    private static final float WIDTH = 340;
    private static final float HEIGHT = 320;

    private CardWindow() {
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        // Over the view from above a card docks beside the world instead of covering it.
        event.enqueueWork(() -> ClientCards.opener(open -> {
            if (!DockCards.dock(open.colony(), open.facility())) {
                open(open.colony(), open.facility());
            }
        }));
    }

    /** Opens the facility's card over whatever screen is showing. */
    public static void open(UUID colony, UUID facility) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        // The view from above restores its screen itself once nothing is open; another screen is put back here.
        // An inspector in front gives way: the card of what it handed over opens in its place.
        Screen parent = Overhead.activeScreen() ? null : LonePanels.under(minecraft.screen);
        Desk desk = new Desk();
        Window window = desk.panel(Window.of(ID, Component.translatable(CardView.ID + "window"), 0f, 0f, WIDTH,
            HEIGHT, 180f, 100f));
        Tokens.name(window.frame(), CardView.ID + "window");
        UIElement holder = CardFooter.holder();
        CardPane shown = new CardPane(holder, window::title, desk.root());
        window.body().addChildren(CardFooter.around(holder, shown));
        shown.show(colony, facility);
        window.setOnClose(() -> back(parent));
        window.onDismiss(() -> back(parent));
        desk.root().addEventListener(UIEvents.TICK, event -> {
            shown.refresh();
            fit(window, holder, shown, WIDTH, HEIGHT);
        });
        ModularUI ui = new ModularUI(UI.of(desk.root(), List.of(
            StylesheetManager.INSTANCE.getStylesheetSafe(StylesheetManager.MC),
            StylesheetManager.INSTANCE.getStylesheetSafe(
                new ResourceLocation("folkways_core", "lss/desk.lss"))), screen -> screen),
            minecraft.player);
        minecraft.setScreen(new Held(ui, parent, colony, facility, window));
        window.open();
    }

    /**
     * Grows the window to show the whole card once it is laid out, its last row included, as far as the screen allows;
     * a card shorter than the window keeps the window's own height. {@code holder} is the element the card is
     * drawn into, its size what the window leaves the card.
     */
    public static void fit(Window window, UIElement holder, CardPane shown, float width, float height) {
        float frame = window.frame().getSizeHeight();
        float held = holder.getSizeHeight();
        if (frame <= 0 || held <= 0) {
            return;
        }
        float wanted = (float) Math.ceil(shown.height() + frame - held);
        window.preferSize(width, Math.max(height, wanted));
    }

    /**
     * Where the card window on screen stands, in GUI pixels, so the world's cards it would be drawn over keep away
     * while it shows: a chest's own card looming behind the chest's facility card reads as one muddle.
     */
    public static Optional<ScreenRectangle> covering() {
        if (!(Minecraft.getInstance().screen instanceof Held held) || held.window == null) {
            return Optional.empty();
        }
        UIElement frame = held.window.frame();
        if (!frame.isDisplayed() || frame.getSizeWidth() <= 0 || frame.getSizeHeight() <= 0) {
            return Optional.empty();
        }
        return Optional.of(new ScreenRectangle(Math.round(frame.getPositionX()), Math.round(frame.getPositionY()),
            Math.round(frame.getSizeWidth()), Math.round(frame.getSizeHeight())));
    }

    private static void back(Screen parent) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof Held) {
            minecraft.setScreen(parent);
        }
    }

    private static final class Held extends ModularUIScreen {
        private final Screen parent;
        private final UUID colony;
        private final UUID facility;
        private final Window window;

        private Held(ModularUI ui, Screen parent, UUID colony, UUID facility, Window window) {
            super(ui, Component.translatable(CardView.ID + "window"));
            this.parent = parent;
            this.colony = colony;
            this.facility = facility;
            this.window = window;
        }

        @Override
        public void init() {
            super.init();
            ClientCards.watch(colony, facility, true);
        }

        @Override
        public void removed() {
            super.removed();
            ClientCards.watch(colony, facility, false);
        }

        @Override
        public void tick() {
            modularUI.tick();
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void onClose() {
            back(parent);
        }
    }
}

package io.github.izakyl.folkways.core.command.client;

import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.client.CardView;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import io.github.izakyl.folkways.core.command.combat.net.ClientUnits;
import io.github.izakyl.folkways.core.command.combat.net.UnitSnapshot;
import io.github.izakyl.folkways.core.facility.api.FacilityDefinition;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.client.ControlReadings;
import io.github.izakyl.folkways.core.front.client.Overhead;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import io.github.izakyl.folkways.core.front.ui.screen.DeskTextures;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The selection's bottom-right command card, and the details window (seats, weapons, stock) it opens on
 * demand. Both are LDLib2 windows laid over the overhead view; their widget is one of the overhead screen's
 * children, so LDLib2 adapters find them, and pointer input over them is routed to them before the RTS tool. A
 * selected facility's card is the dock's instead, which stands it in the world beside the facility.
 */
final class UnitWindow {
    static final String ID = "folkways_rts_unit";
    static final String DETAILS = "folkways_rts_unit_details";
    static final float WIDTH = 186;
    static final float DETAILS_WIDTH = 212;
    private static final float TOP = 28;
    private static final float RIGHT = 2;
    private static final float BOTTOM = 2;
    private static final float GAP = 4;
    /** A tab of the selected facilities: its height, and the most of a facility's name it shows, in pixels. */
    private static final float TAB_HEIGHT = 12;
    private static final int TAB_NAME = 64;
    private static final String DOCK = "folkways.dock.";

    /** What a selection's command card is drawn from. */
    interface Panel {
        Component title();

        UIElement commands();

        float preferredHeight();

        float preferredWidth();

        boolean press(String token);
    }

    /** What the windows need from the RTS tool that owns selection and command input. */
    interface Host {
        /** The single vehicle or squad the selection is, if it is one. */
        Optional<UnitSnapshot.Unit> focus();

        Set<UUID> selectedResidents();

        Set<UUID> selectedVehicles();

        /** Selected player facilities; they are never selected together with residents or vehicles. */
        Set<UUID> selectedFacilities();

        void failed(Component reason);

        void selectResidents(Set<UUID> residents);

        void selectVehicle(UUID vehicle);

        void selectFacility(UUID facility);

        CombatController.Command armed();

        void arm(CombatController.Command command);

        void pickFacilityTarget(UUID facility, int index, Card.Element.Target target);

        void stop();

        /** Whether a plain right-click on the ground attack-moves rather than moves. */
        boolean attackMoveDefault();

        void attackMoveDefault(boolean attack);

        /** The squad order's state line, for the selection strip's tooltip. */
        Component orders();
    }

    private final Host host;
    private Screen screen;
    private ModularUI ui;
    private Window window;
    private Window details;
    private Panel panel;
    private UnitPanel detailPanel;
    private Object drawn;
    private Object detailDrawn;
    private Set<UUID> dismissed;
    private boolean hiding;
    private boolean detailsWanted;
    private final Set<Integer> captured = new HashSet<>();
    private final Map<Long, UUID> pending = new LinkedHashMap<>();
    private int laidWidth = -1, laidHeight = -1, laidDetails = -1;
    private UIElement desk;
    private com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog popup;
    private final UIElement facilityBody = new UIElement()
        .layout(layout -> layout.flexDirection(FlexDirection.COLUMN).gapAll(2).widthPercent(100).flexGrow(1)
            .flexShrink(1).minHeight(0));
    private final Dock.Content docked = new Docked();
    /** The selected facilities in the order they were picked, each a tab of the dock; one shows its card. */
    private final List<UUID> tabs = new ArrayList<>();
    private UUID tab;
    private final UIElement tabStrip = Rows.strip();
    private Object tabsDrawn;
    private final Button pin = new Button().setText(Component.literal("⚑"));

    /** The selected facility's card, as the dock shows it: standing beside the facility. */
    private final class Docked implements Dock.Content {
        @Override
        public Component title() {
            return panel instanceof FacilityCard ? panel.title() : Component.empty();
        }

        @Override
        public UIElement body() {
            return facilityBody;
        }

        @Override
        public float height() {
            return (panel instanceof FacilityCard card ? card.preferredHeight() - FacilityCard.TITLE_AND_FRAME + 4
                : 60) + (tabStrip.isDisplayed() ? TAB_HEIGHT + 2 : 0);
        }

        @Override
        public List<UIElement> titleActions() {
            return List.of(pin);
        }

        @Override
        public float width() {
            // Its pin stands in the title bar beside the name, which must not be cut short for it.
            return panel instanceof FacilityCard card ? card.preferredWidth(titleActions().size()) : Dock.WIDTH;
        }

        @Override
        public boolean compact() {
            return true;
        }


        @Override
        public boolean standing() {
            return true;
        }

        @Override
        public Optional<Dock.Spot> stands() {
            return panel instanceof FacilityCard card ? card.spot() : Optional.empty();
        }

        @Override
        public void closed() {
            if (!hiding) {
                dismissed = selection();
                drawn = null;
            }
        }
    }

    UnitWindow(Host host) {
        this.host = host;
        tabStrip.layout(layout -> layout.gapAll(2).height(TAB_HEIGHT).flexWrap(FlexWrap.NO_WRAP).flexShrink(0));
        Tokens.name(tabStrip, DOCK + "tabs");
        tabStrip.setDisplay(false);
        pin.layout(layout -> layout.width(11).height(11).paddingAll(0).flexShrink(0));
        pin.style(style -> style.tooltips(Component.translatable(DOCK + "pin"),
            Component.translatable(DOCK + "pin.tip")));
        Tokens.name(pin, DOCK + "pin");
        pin.setOnClick(event -> {
            if (event.button == 0 && tab != null) {
                ControlReadings.pin(tab, !ControlReadings.pinned(tab));
                pinned();
            }
        });
    }

    /** The facility whose card the dock shows, of those selected. */
    Optional<UUID> activeFacility() {
        return Optional.ofNullable(tab);
    }

    private void pinned() {
        if (tab != null && ControlReadings.pinned(tab)) {
            pin.addClass("folkways_chosen");
        } else {
            pin.removeClass("folkways_chosen");
        }
    }

    /** Called for every (re)initialisation of the overhead screen; the widget must be re-added each time. */
    void attach(Screen target, Consumer<GuiEventListener> add) {
        if (screen != target) {
            detach();
            screen = target;
            UIElement root = new UIElement()
                .layout(layout -> layout.widthPercent(100).heightPercent(100));
            root.addClass("folkways_desk");
            root.setAllowHitTest(false);
            DeskTextures.installPopups(root);
            window = Window.of(ID, Component.translatable("folkways.rts.unit.title"), 0, 0, WIDTH, 120, 120, 60);
            window.setOnClose(() -> {
                if (!hiding) {
                    dismissed = selection();
                    detailsWanted = false;
                }
            });
            details = Window.of(DETAILS, Component.translatable("folkways.rts.unit.details"), 0, 0, DETAILS_WIDTH,
                160, 160, 80);
            details.setOnClose(() -> {
                if (!hiding) {
                    detailsWanted = false;
                    drawn = null;
                }
            });
            root.addChildren(window.frame(), details.frame());
            desk = root;
            ui = new ModularUI(UI.of(root, List.of(
                StylesheetManager.INSTANCE.getStylesheetSafe(StylesheetManager.MC),
                StylesheetManager.INSTANCE.getStylesheetSafe(
                    ResourceLocation.fromNamespaceAndPath("folkways_core", "lss/desk.lss")))),
                Minecraft.getInstance().player);
            drawn = null;
            detailDrawn = null;
        }
        ui.setScreenAndInit(target);
        add.accept(ui.getWidget());
        laidWidth = laidHeight = laidDetails = -1;
    }

    void detach() {
        if (ui != null) {
            ui.onRemoved();
        }
        ui = null;
        screen = null;
        window = null;
        details = null;
        panel = null;
        detailPanel = null;
        drawn = null;
        detailDrawn = null;
        captured.clear();
    }

    boolean attachedTo(Screen target) {
        return ui != null && screen == target;
    }

    void pickFacilityTarget(UUID facility, int index, Card.Element.Target target) {
        host.pickFacilityTarget(facility, index, target);
    }

    void track(long request, UUID unit) {
        pending.put(request, unit);
    }

    private Set<UUID> selection() {
        Set<UUID> all = new HashSet<>(host.selectedResidents());
        all.addAll(host.selectedVehicles());
        all.addAll(host.selectedFacilities());
        return all;
    }

    void tick() {
        receipts();
        if (ui == null) {
            return;
        }
        if (Minecraft.getInstance().screen != screen) {
            detach();
            return;
        }
        ui.tick();
        Set<UUID> selection = selection();
        ControlReadings.selected(host.selectedFacilities(),
            Dock.shown().orElse(null) == docked ? Optional.ofNullable(tab) : Optional.empty());
        if (selection.isEmpty() || selection.equals(dismissed)) {
            if (selection.isEmpty()) {
                dismissed = null;
                detailsWanted = false;
            }
            hide();
            return;
        }
        dismissed = null;
        Optional<UnitSnapshot.Unit> focus = host.focus();
        if (host.selectedResidents().isEmpty() && host.selectedVehicles().isEmpty()) {
            detailsWanted = false;
            closeDetails();
            facilities(selection);
            return;
        }
        List<UnitSnapshot.Unit> vehicles = host.selectedVehicles().stream().map(ClientUnits::unit)
            .flatMap(Optional::stream).toList();
        // Only what the buttons say: health and energy live in the world, so a meter tick does not rebuild the card
        // (and close a picker opened from it).
        Object signature = List.of(selection, vehicles.stream().map(unit -> List.of(unit.id(), unit.name().getString(),
                unit.capabilities(), unit.seats().stream().map(seat -> seat.occupant().map(Object::toString).orElse(""))
                    .toList(), unit.releaseWhenIdle(), unit.passengers(), unit.altitude(),
                ClientUnits.vehicleProfile(unit.id()).map(profile -> profile.id().toString()).orElse(""))).toList(),
            focus.map(UnitSnapshot.Unit::id).map(Object::toString).orElse(""),
            focus.map(UnitSnapshot.Unit::launchable).orElse(false), host.armed(), host.attackMoveDefault(),
            ClientUnits.vehicleProfiles(), detailsWanted, host.orders().getString());
        if (Dock.shown().orElse(null) == docked) {
            hiding = true;
            Dock.close(docked);
            hiding = false;
        }
        if (!Objects.equals(signature, drawn)) {
            drawn = signature;
            UnitPanel commands = new UnitPanel(this, focus, vehicles, host.selectedResidents());
            panel = commands;
            window.title(panel.title());
            window.body().clearAllChildren();
            UIElement body = panel.commands();
            if (!vehicles.isEmpty()) {
                // A vehicle's orders stand where a facility's card does, and are found by the same name.
                Tokens.name(body, CardView.ID + "body");
            }
            window.body().addChildren(body);
            if (!window.isOpen()) {
                window.open();
            }
            laidWidth = laidHeight = -1;
        }
        if (detailsWanted && focus.isPresent()) {
            Object detailSignature = detailSignature(focus.get());
            if (!Objects.equals(detailSignature, detailDrawn)) {
                float scroll = detailPanel != null && detailDrawn != null ? detailPanel.scroll() : 0;
                detailDrawn = detailSignature;
                detailPanel = new UnitPanel(this, focus, vehicles, host.selectedResidents());
                details.title(detailPanel.title());
                details.body().clearAllChildren();
                details.body().addChildren(detailPanel.details());
                detailPanel.scroll(scroll);
                if (!details.isOpen()) {
                    details.open();
                }
                laidDetails = -1;
            }
        } else {
            closeDetails();
        }
        place();
    }

    /**
     * The card of selected facilities, rebuilt when the facility or what the server last told changes. Each selected
     * facility is a tab over the card, in the order they were picked; the last picked shows until another tab is.
     */
    private void facilities(Set<UUID> selection) {
        Set<UUID> chosen = host.selectedFacilities();
        tabs.removeIf(id -> !chosen.contains(id));
        chosen.stream().filter(id -> !tabs.contains(id)).sorted().forEach(id -> {
            tabs.add(id);
            tab = id;
        });
        List<UnitSnapshot.Unit> facilities = tabs.stream().map(ClientUnits::unit)
            .flatMap(Optional::stream).filter(unit -> unit.kind() == UnitSnapshot.Kind.FACILITY).toList();
        if (facilities.stream().noneMatch(unit -> unit.id().equals(tab))) {
            tab = facilities.isEmpty() ? null : facilities.getLast().id();
        }
        List<UnitSnapshot.Unit> shown = facilities.stream().filter(unit -> unit.id().equals(tab)).toList();
        var live = shown.size() == 1 ? ClientUnits.facilityStatus(shown.getFirst().id()) : Optional.empty();
        Object signature = Arrays.asList("facility", selection, shown, live, Overhead.edgeScroll());
        if (!Objects.equals(signature, drawn)) {
            drawn = signature;
            if (!(panel instanceof FacilityCard card) || !card.refresh(shown)) {
                panel = new FacilityCard(this, shown);
                facilityBody.clearAllChildren();
                facilityBody.addChildren(tabStrip, panel.commands());
            }
        }
        tabs(facilities);
        pinned();
        if (window.isOpen()) {
            hiding = true;
            window.close();
            hiding = false;
        }
        // A facility with nothing to work on its control side has no card standing beside it.
        if (panel instanceof FacilityCard card && card.empty() && facilities.size() < 2) {
            if (Dock.shown().orElse(null) == docked) {
                hiding = true;
                Dock.close(docked);
                hiding = false;
            }
        } else if (Dock.shown().orElse(null) != docked) {
            Dock.show(docked);
        }
    }

    /** The tabs over the card: one for each selected facility, the one shown marked; hidden for one facility. */
    private void tabs(List<UnitSnapshot.Unit> facilities) {
        Object signature = Arrays.asList(facilities.stream().map(unit -> List.of(unit.id(), unit.name().getString()))
            .toList(), tab);
        if (Objects.equals(signature, tabsDrawn)) {
            return;
        }
        tabsDrawn = signature;
        tabStrip.clearAllChildren();
        tabStrip.setDisplay(facilities.size() > 1);
        var font = Minecraft.getInstance().font;
        for (int index = 0; index < facilities.size(); index++) {
            UnitSnapshot.Unit unit = facilities.get(index);
            String name = unit.name().getString();
            Component label = Component.literal(font.width(name) > TAB_NAME
                ? font.plainSubstrByWidth(name, TAB_NAME - font.width("…")) + "…" : name);
            Button press = new Button().setText(label);
            press.layout(layout -> layout.height(TAB_HEIGHT).paddingHorizontal(3).flexShrink(0));
            press.style(style -> style.tooltips(unit.name()));
            Tokens.name(press, DOCK + "tab." + (index + 1));
            if (unit.id().equals(tab)) {
                press.addClass("folkways_chosen");
            }
            UUID id = unit.id();
            press.setOnClick(event -> {
                if (event.button == 0 && !id.equals(tab)) {
                    tab = id;
                    drawn = null;
                }
            });
            tabStrip.addChildren(press);
        }
    }

    private Object detailSignature(UnitSnapshot.Unit unit) {
        // Live faces and meters draw themselves; only what the rows say needs a rebuild.
        var residents = ClientUnits.snapshot().map(UnitSnapshot::residents).orElse(List.of());
        var crew = new HashSet<UUID>(unit.members());
        unit.seats().forEach(seat -> seat.occupant().ifPresent(crew::add));
        return List.of(unit, residents.stream().filter(resident -> crew.contains(resident.id())).toList(),
            ClientUnits.vehicleProfiles(), ClientUnits.vehicleInventory(unit.id()), CombatController.aboard(crew));
    }

    private void hide() {
        hiding = true;
        if (window != null && window.isOpen()) {
            window.close();
        }
        Dock.close(docked);
        hiding = false;
        closeDetails();
        drawn = null;
        panel = null;
    }

    private void closeDetails() {
        if (details != null && details.isOpen()) {
            hiding = true;
            details.close();
            hiding = false;
        }
        detailDrawn = null;
        detailPanel = null;
    }

    private void place() {
        var mc = Minecraft.getInstance().getWindow();
        int width = mc.getGuiScaledWidth(), height = mc.getGuiScaledHeight();
        float floor = height - BOTTOM;
        float h = Math.min(panel.preferredHeight(), Math.max(60, floor - TOP));
        float w = Math.min(panel.preferredWidth(), width - 2 * RIGHT);
        float left = Math.max(RIGHT, width - RIGHT - w);
        float top = floor - h;
        window.frame().setDisplay(window.isOpen());
        details.frame().setDisplay(details.isOpen());
        int key = Objects.hash(Math.round(left), Math.round(top), Math.round(h), Math.round(w));
        if (laidWidth != width || laidHeight != key) {
            laidWidth = width;
            laidHeight = key;
            window.frame().layout(layout -> layout.left(left).top(top).width(w).height(h));
            laidDetails = -1;
        }
        if (detailPanel != null && details.isOpen()) {
            float dw = Math.min(DETAILS_WIDTH, width - 2 * RIGHT);
            float dh = Math.min(detailPanel.preferredHeight(), Math.max(60, top - GAP - TOP));
            float dl = width - RIGHT - dw;
            float dt = Math.max(TOP, top - GAP - dh);
            int detailKey = Objects.hash(Math.round(dl), Math.round(dt), Math.round(dw), Math.round(dh));
            if (laidDetails != detailKey) {
                laidDetails = detailKey;
                details.frame().layout(layout -> layout.left(dl).top(dt).width(dw).height(dh));
            }
        }
    }

    private void receipts() {
        var iterator = pending.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var reply = ClientUnits.receipt(entry.getKey());
            if (reply.isEmpty()) {
                continue;
            }
            iterator.remove();
            if (!reply.get().result().accepted()) {
                host.failed(reply.get().result().message());
            }
        }
        if (pending.size() > 64) {
            pending.remove(pending.keySet().iterator().next());
        }
    }

    /**
     * Where the card's pickers open: the whole overlay, so a picker stands centred on the screen rather than
     * squeezed into (and drawn under the icons of) the small card that asked for it.
     */
    UIElement desk() {
        return desk;
    }

    /** Remembers the card's open picker, so Esc closes it before it clears the selection. */
    void popup(com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog dialog) {
        popup = dialog;
    }

    /** Closes the card's open picker; false when none is open. */
    boolean closePopup() {
        if (popup == null || popup.getParent() == null) {
            popup = null;
            return false;
        }
        popup.close();
        popup = null;
        return true;
    }

    /** Presses the command card's button with this token, as a hotkey does; false when the card has none. */
    boolean press(String token) {
        boolean shown = window != null && window.isOpen() || panel instanceof FacilityCard
            && Dock.shown().orElse(null) == docked;
        return panel != null && shown && panel.press(token);
    }

    /** Opens or closes the details window for the focused unit. */
    void toggleDetails() {
        detailsWanted = !detailsWanted;
        drawn = null;
    }

    boolean detailsOpen() {
        return detailsWanted;
    }

    Host host() {
        return host;
    }

    UIElement root() {
        return window == null ? null : window.frame();
    }

    /** The screen areas the open windows cover, in GUI pixels. */
    List<ScreenRectangle> covered() {
        List<ScreenRectangle> covered = new java.util.ArrayList<>();
        for (Window open : new Window[] {window, details}) {
            if (open != null && open.isOpen() && open.frame().isDisplayed()) {
                UIElement frame = open.frame();
                covered.add(new ScreenRectangle(Math.round(frame.getPositionX()), Math.round(frame.getPositionY()),
                    Math.round(frame.getSizeWidth()), Math.round(frame.getSizeHeight())));
            }
        }
        return covered;
    }

    // --- pointer routing: a press that lands on a window belongs to it for its drag and release ---

    private boolean over(double x, double y) {
        if (ui == null || window == null || !window.isOpen() && !details.isOpen()) {
            return false;
        }
        ui.refreshHoveredElementAtScreen((float) x, (float) y);
        return ui.getLastHoveredElement() != null;
    }

    boolean pressed(double x, double y, int button) {
        if (!over(x, y)) {
            return false;
        }
        captured.add(button);
        ui.getWidget().mouseClicked(x, y, button);
        return true;
    }

    boolean dragged(double x, double y, int button, double dx, double dy) {
        if (!captured.contains(button)) {
            return false;
        }
        ui.getWidget().mouseDragged(x, y, button, dx, dy);
        return true;
    }

    boolean released(double x, double y, int button) {
        if (!captured.remove(button)) {
            return false;
        }
        if (ui != null) {
            ui.getWidget().mouseReleased(x, y, button);
        }
        return true;
    }

    boolean scrolled(double x, double y, double dx, double dy) {
        if (!over(x, y)) {
            return false;
        }
        ui.getWidget().mouseScrolled(x, y, dx, dy);
        return true;
    }

    /** The scroll view gets the remaining height; the window body lays it out. */
    static ScrollerView scroller() {
        return io.github.izakyl.folkways.core.front.api.ui.Rows.fills(
            io.github.izakyl.folkways.core.front.api.ui.Rows.box());
    }
}

package io.github.izakyl.folkways.core.command.client;

import io.github.izakyl.folkways.core.card.client.ClientCards;
import io.github.izakyl.folkways.core.card.api.Card;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import io.github.izakyl.folkways.core.command.combat.net.ClientUnits;
import io.github.izakyl.folkways.core.command.combat.net.UnitSnapshot;
import io.github.izakyl.folkways.core.facility.api.FacilityDefinition;
import io.github.izakyl.folkways.core.front.client.ControlMenus;
import io.github.izakyl.folkways.core.front.client.Overhead;
import dev.vfyjxf.taffy.style.FlexDirection;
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
 * facility's controls are not here but in its menu beside its mark ({@link ControlMenus}), which this fills.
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

        void failed(Component reason);

        void selectResidents(Set<UUID> residents);

        void selectVehicle(UUID vehicle);

        CombatController.Command armed();

        void arm(CombatController.Command command);

        void pickFacilityTarget(UUID facility, int index, Card.Element.Target target);

        /** Whether this command of a facility's card waits for its target to be picked in the world. */
        boolean picking(Card.Element element);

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
    private final Map<UUID, UUID> watched = new LinkedHashMap<>();
    private int laidWidth = -1, laidHeight = -1, laidDetails = -1;
    private UIElement desk;
    private com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog popup;

    UnitWindow(Host host) {
        this.host = host;
        ControlMenus.provider(new ControlMenus.Provider() {
            @Override
            public Optional<ControlMenus.Content> menu(UUID facility) {
                return facility(facility).filter(UnitWindow::workable).map(unit -> new FacilityMenu(UnitWindow.this,
                    unit));
            }

            @Override
            public boolean controls(UUID facility) {
                return facility(facility).filter(UnitWindow::workable).isPresent();
            }
        });
    }

    private static Optional<UnitSnapshot.Unit> facility(UUID id) {
        return ClientUnits.unit(id).filter(unit -> unit.kind() == UnitSnapshot.Kind.FACILITY
            && unit.facility().isPresent());
    }

    // Whether a facility has anything to work from its menu: controls on its control side, or posts to crew.
    static boolean workable(UnitSnapshot.Unit unit) {
        UnitSnapshot.FacilityUnit facility = unit.facility().orElseThrow();
        return facility.posts() > 0 || !FacilityCard.QUADRANT.of(ClientUnits.facilityStatus(unit.id())
            .map(io.github.izakyl.folkways.core.card.net.CardStatus::card).orElseGet(facility::card)).isEmpty();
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
            window.compactTitle(true);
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
        if (Minecraft.getInstance().getConnection() == null) {
            watched.clear();
        } else {
            watch(Set.of());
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
        watch(host.selectedVehicles());
        Set<UUID> selection = selection();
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
        List<UnitSnapshot.Unit> vehicles = host.selectedVehicles().stream().map(ClientUnits::unit)
            .flatMap(Optional::stream).toList();
        // Only what the buttons say: health and energy live in the world, so a meter tick does not rebuild the card
        // (and close a picker opened from it).
        Object signature = List.of(selection, vehicles.stream().map(unit -> List.of(unit.id(), unit.name().getString(),
                unit.seats().stream().map(seat -> seat.occupant().map(Object::toString).orElse(""))
                    .toList(), unit.releaseWhenIdle(), unit.passengers(),
                ClientUnits.vehicleProfile(unit.id()).map(profile -> profile.id().toString()).orElse(""),
                UnitPanel.card(unit), unit.altitude(), ClientUnits.facilityStatus(unit.id()).map(status ->
                    status.disabled()).orElse(Map.of()), UnitPanel.card(unit).stream().filter(host::picking).toList()))
                .toList(),
            Overhead.edgeScroll(),
            focus.map(UnitSnapshot.Unit::id).map(Object::toString).orElse(""),
            host.armed(), host.attackMoveDefault(),
            ClientUnits.vehicleProfiles(), detailsWanted, host.orders().getString());
        if (!Objects.equals(signature, drawn)) {
            drawn = signature;
            UnitPanel commands = new UnitPanel(this, focus, vehicles, host.selectedResidents());
            panel = commands;
            window.title(panel.title());
            window.body().clearAllChildren();
            window.body().addChildren(panel.commands());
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

    /** While hulls are selected the server tells this client their cards' live status, as it does an open menu's. */
    private void watch(Set<UUID> vehicles) {
        Map<UUID, UUID> wanted = new LinkedHashMap<>();
        for (UUID id : vehicles) {
            ClientUnits.unit(id).filter(unit -> unit.facility().isPresent()).flatMap(UnitSnapshot.Unit::owner)
                .ifPresent(colony -> wanted.put(id, colony));
        }
        watched.entrySet().removeIf(entry -> {
            boolean over = !entry.getValue().equals(wanted.get(entry.getKey()));
            if (over) {
                ClientCards.watch(entry.getValue(), entry.getKey(), false);
            }
            return over;
        });
        wanted.forEach((id, colony) -> {
            if (watched.putIfAbsent(id, colony) == null) {
                ClientCards.watch(colony, id, true);
            }
        });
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
            // A long command menu can leave too little space above it for the squad list.
            boolean beside = top - GAP - TOP < detailPanel.preferredHeight() && left - GAP - dw >= RIGHT;
            float room = (beside ? floor : top - GAP) - TOP;
            float dh = Math.min(detailPanel.preferredHeight(), Math.max(60, room));
            float dl = (beside ? left - GAP : width - RIGHT) - dw;
            float dt = Math.max(TOP, (beside ? floor : top - GAP) - dh);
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
        // Selected hulls answer the slot keys before a facility menu left open beside them.
        if (token.startsWith("facility.") && host.selectedVehicles().isEmpty()) {
            return ControlMenus.press(token);
        }
        return panel != null && window != null && window.isOpen() && panel.press(token);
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

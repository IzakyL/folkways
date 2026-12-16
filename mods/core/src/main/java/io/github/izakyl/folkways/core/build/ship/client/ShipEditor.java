package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.mojang.blaze3d.platform.InputConstants;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.build.ShipEditorPackets;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.ShipSource;
import io.github.izakyl.folkways.core.build.draft.client.KnobValues;
import io.github.izakyl.folkways.core.build.district.client.DistrictKnobs;
import io.github.izakyl.folkways.core.build.ship.RoomPort;
import io.github.izakyl.folkways.core.build.ship.ShipAssemblies;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import io.github.izakyl.folkways.core.build.ship.ShipEdits;
import io.github.izakyl.folkways.core.build.ship.ShipStyle;
import io.github.izakyl.folkways.core.build.ship.ShipStyles;
import io.github.izakyl.folkways.core.front.api.Books;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.DeskTextures;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The airship editor: a room taken from the tray is held over the ship and snaps to the free port nearest the
 * pointer that it fits, or shows red with why it cannot; a click puts it there. The room picked is told in the
 * inspector; the checks and the ship's mass open in windows of their own. Nothing is built until it is saved: as a
 * blueprint, or as an order to change a ship already built.
 */
@OnlyIn(Dist.CLIENT)
public final class ShipEditor {

    static final String ID = "folkways_ship_editor";
    static final String TOKEN = ShipLook.TOKEN;
    private static final float TRAY = 136f;
    private static final float CARD = 160f;
    private static final float EDGE = 6f;
    // The ship's space: a dusk sky, so the blocks and the port plugs read against it.
    private static final int SKY = 0xFF2A3540;
    private static final int HISTORY = 40;
    // How far from the pointer a held room still looks for a port to snap to.
    private static final double REACH = 10;

    /** Where a saved ship goes. */
    public sealed interface Target {
        String name();
    }

    /** A new blueprint on the player's shelf. */
    public record Fresh(String name) implements Target {
    }

    /** The player's own blueprint of that name, saved over. */
    public record Shelved(String name) implements Target {
    }

    /** An order to change a built ship. */
    public record Built(UUID building, String name) implements Target {
    }

    /** A room in hand: what it is and how it is set. */
    private record Held(ResourceLocation pattern, CompoundTag knobs) {
    }

    /** Where a held room would go at one free port: the ways it fits, or every way it was tried and why not. */
    private record Aim(Optional<ShipAssembly.End> end, List<ShipAssemblies.Snap> fitting,
            List<ShipAssemblies.Snap> tried, String reason) {
    }

    private final ShipAssemblies assemblies = new ShipAssemblies();
    private final Predicate<String> loaded = ModList.get()::isLoaded;
    private final Target target;
    private final ShipStyle style;
    private record State(ShipAssembly assembly, String source) {}

    private final ShipScript script;
    private final ShipTree tree;
    private final Deque<State> undone = new ArrayDeque<>();
    private ShipAssembly assembly;

    private Optional<UUID> room = Optional.empty();
    private Optional<ShipAssembly.End> port = Optional.empty();
    private List<BoundingBox> refused = List.of();
    private Map<UUID, ShipAssemblies.Geometry> drawn = Map.of();
    private ShipAssemblies.Check check = new ShipAssemblies.Check(List.of(), List.of(), List.of());

    private Optional<Held> held = Optional.empty();
    private int turn;
    private Aim aim;

    private final EditorLayers layers = new EditorLayers(EnumSet.of(EditorLayers.Layer.PORTS,
        EditorLayers.Layer.WIRING, EditorLayers.Layer.REFUSED, EditorLayers.Layer.BALANCE),
        EnumSet.of(EditorLayers.Layer.PORTS, EditorLayers.Layer.REFUSED));
    private final ShipScene scene = new ShipScene(true, layers);
    private final EditorChrome chrome;
    private final UIElement rooms = Rows.page();
    private final Label roomsSaying = Rows.note(Component.empty());
    private final UIElement card = Rows.page();
    private final UIElement checks = Rows.page();
    private final UIElement mass = Rows.page();
    private final Window tray;
    private final Window inspector;
    private final Window checkWindow;
    private final Window massWindow;
    private TextField name;
    private Button undo;
    private Button save;

    private ShipEditor(ShipAssembly assembly, Target target, ShipStyle style, Component title) {
        this.assembly = assembly;
        this.target = target;
        this.style = style;
        this.chrome = new EditorChrome(TOKEN, title, layers);
        script = new ShipScript(chrome, assembly, () -> name.getValue(), this::apply);
        tree = new ShipTree(this::focus, end -> {
            room = Optional.empty();
            port = Optional.of(end);
            refresh();
        }, net -> {
            layers.set(EditorLayers.Layer.WIRING, true);
            BoundingBox.encapsulatingPositions(net.cells().stream().map(ShipAssembly.RouteCell::at).toList())
                .ifPresent(scene::frame);
        });
        var window = Minecraft.getInstance().getWindow();
        float width = window.getGuiScaledWidth();
        float height = window.getGuiScaledHeight();
        float top = EditorChrome.BAR + EDGE;
        tray = Window.of("editor.ship.tray", Component.translatable(TOKEN + ".rooms"), EDGE, top, TRAY,
            Math.min(300, height - top - EDGE), 110, 90).anchored();
        inspector = Window.of("editor.ship.inspector", Component.translatable(TOKEN + ".card"),
            width - EDGE - CARD, top, CARD, Math.min(250, height - top - 70), 120, 80).anchored();
        checkWindow = Window.of("editor.ship.checks", Component.translatable(TOKEN + ".checks"),
            width - 2 * EDGE - CARD - 190, top, 190, 170, 120, 60).anchored();
        massWindow = Window.of("editor.ship.mass", Component.translatable(TOKEN + ".mass"),
            width - 2 * EDGE - CARD - 170, top + 180, 170, 96, 120, 60).anchored();
    }

    /** Opens the editor on an assembly; an empty one starts with the pick of a first room. */
    public static void open(ShipAssembly assembly, Target target) {
        Optional<ShipStyle> style = assembly.rooms().isEmpty()
            ? ShipStyles.all().values().stream().findFirst()
            : ShipStyles.of(assembly.rooms().getFirst().pattern());
        Minecraft minecraft = Minecraft.getInstance();
        if (style.isEmpty()) {
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(Component.translatable(TOKEN + ".no_style"), true);
            }
            return;
        }
        Component title = Component.translatable(TOKEN + (target instanceof Built ? ".title.edit" : ".title"));
        var editor = new ShipEditor(assembly, target, style.get(), title);
        UIElement root = editor.build();
        ModularUI ui = new ModularUI(UI.of(root, List.of(
            StylesheetManager.INSTANCE.getStylesheetSafe(StylesheetManager.MC),
            StylesheetManager.INSTANCE.getStylesheetSafe(
                ResourceLocation.fromNamespaceAndPath("folkways_core", "lss/desk.lss"))),
            screen -> screen), minecraft.player);
        minecraft.setScreen(new EditorSpace(ui, title, minecraft.screen, editor.scene, editor.chrome,
            editor.new Keys()));
    }

    // ------------------------------------------------------------------------------------------------- layout

    /**
     * The whole screen is the ship's own space, flown over as the view from above is; along the top the bar, then
     * the tray of rooms at the left and the inspector at the right, both windows that can be moved or closed.
     */
    private UIElement build() {
        UIElement root = new UIElement().layout(layout -> layout.widthPercent(100).heightPercent(100));
        root.addClass("folkways_desk");
        DeskTextures.installPopups(root);
        Tokens.name(root, ID);

        scene.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(0).top(0)
            .widthPercent(100).heightPercent(100));
        scene.style(style -> style.background(new ColorRectTexture(SKY)));
        scene.setOnSelected((at, face) -> clicked(at));
        scene.onEmpty(this::unpick);
        Tokens.name(scene, TOKEN + ".scene");

        chrome.lead("leave", Component.translatable(TOKEN + ".leave"), this::close);
        chrome.lead("tray", Component.translatable(TOKEN + ".rooms"), () -> toggle(tray));
        chrome.lead("tree", ShipTree.title(), () -> toggle(tree.window));
        chrome.lead("source", ShipScript.title(), () -> toggle(script.window));
        chrome.gap();
        undo = chrome.lead("undo", Component.translatable(TOKEN + ".undo"), this::undo);
        chrome.lead("fit", Component.translatable(TOKEN + ".fit"), this::fit);
        chrome.layersButton();
        name = chrome.name(TOKEN + ".name");
        name.setValue(target.name(), false);
        name.setTextRegexValidator("[^\\\\:*?\"<>|]{0,64}");
        save = chrome.trail("save", Component.translatable(TOKEN + (target instanceof Built ? ".order" : ".save")),
            this::save);
        chrome.helpButton();
        chrome.shortcuts(List.of(
            new EditorChrome.Shortcut("WASD", Component.translatable(EditorChrome.KEY + "key.fly")),
            new EditorChrome.Shortcut("Space / Shift", Component.translatable(EditorChrome.KEY + "key.climb")),
            new EditorChrome.Shortcut("MMB / Alt+MMB", Component.translatable(EditorChrome.KEY + "key.pan")),
            new EditorChrome.Shortcut("Wheel", Component.translatable(EditorChrome.KEY + "key.zoom")),
            new EditorChrome.Shortcut("LMB", Component.translatable(TOKEN + ".key.place")),
            new EditorChrome.Shortcut("Shift+LMB", Component.translatable(EditorChrome.KEY + "key.again")),
            new EditorChrome.Shortcut("R", Component.translatable(TOKEN + ".key.turn")),
            new EditorChrome.Shortcut("G", Component.translatable(TOKEN + ".key.move")),
            new EditorChrome.Shortcut("Del", Component.translatable(EditorChrome.KEY + "key.delete")),
            new EditorChrome.Shortcut("Esc / RMB", Component.translatable(EditorChrome.KEY + "key.cancel")),
            new EditorChrome.Shortcut("X", Component.translatable(EditorChrome.KEY + "key.wiring")),
            new EditorChrome.Shortcut("F", Component.translatable(EditorChrome.KEY + "key.fit")),
            new EditorChrome.Shortcut("Ctrl+Z", Component.translatable(EditorChrome.KEY + "key.undo")),
            new EditorChrome.Shortcut("?", Component.translatable(EditorChrome.KEY + "key.help"))));

        ScrollerView roomList = Rows.fills(Rows.box());
        rooms.layout(layout -> layout.gapAll(1));
        roomList.addScrollViewChild(rooms);
        tray.body().addChildren(roomsSaying, roomList, legend());

        ScrollerView cardBox = Rows.fills(Rows.box());
        card.layout(layout -> layout.gapAll(2));
        cardBox.addScrollViewChild(card);
        inspector.body().addChildren(cardBox);

        ScrollerView checkBox = Rows.fills(Rows.box());
        checks.layout(layout -> layout.gapAll(1));
        checkBox.addScrollViewChild(checks);
        checkWindow.body().addChildren(checkBox);
        massWindow.body().addChildren(mass);
        massWindow.setOnClose(() -> layers.set(EditorLayers.Layer.BALANCE, false));

        root.addChildren(scene, tray.frame(), inspector.frame(), checkWindow.frame(), massWindow.frame(),
            tree.window.frame(), script.window.frame(), scene.wiring.controls, chrome.root);
        root.addEventListener(UIEvents.TICK, event -> hover());
        layers.listen(this::refresh);
        tray.open();
        inspector.open();
        refresh();
        return root;
    }

    private static void toggle(Window window) {
        if (window.isOpen()) {
            window.close();
        } else {
            window.open();
        }
    }

    private void close() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof EditorSpace space && space.scene == scene) {
            space.onClose();
        }
    }

    private void unpick() {
        if (room.isEmpty() && port.isEmpty()) {
            return;
        }
        room = Optional.empty();
        port = Optional.empty();
        refused = List.of();
        refresh();
    }

    private static UIElement legend() {
        UIElement legend = Rows.page();
        legend.layout(layout -> layout.gapAll(1).flexShrink(0));
        legend.addChildren(EditorRail.section(Component.translatable(TOKEN + ".legend")));
        UIElement grid = new UIElement().layout(layout -> layout.flexDirection(FlexDirection.ROW)
            .flexWrap(dev.vfyjxf.taffy.style.FlexWrap.WRAP).widthPercent(100).gapAll(1));
        for (String type : ShipLook.TYPE_ORDER) {
            grid.addChildren(swatch(ShipLook.typeColor(type), ShipLook.type(type)));
        }
        legend.addChildren(grid);
        return legend;
    }

    private static UIElement swatch(int color, Component text) {
        UIElement chip = new UIElement().layout(layout -> layout.width(6).height(6).flexShrink(0))
            .style(style -> style.background(new ColorRectTexture(0xFF000000 | color)));
        Label label = Rows.value(text);
        label.textStyle(style -> style.textColor(Inks.QUIET));
        label.layout(layout -> layout.flexShrink(1).minWidth(0));
        label.setOverflowVisible(false);
        return Rows.strip().layout(layout -> layout.height(10).widthPercent(100).gapAll(3)).addChildren(chip, label);
    }

    // --------------------------------------------------------------------------------------------- refreshing

    private void refresh() {
        Map<UUID, ShipAssemblies.Geometry> geometries = new LinkedHashMap<>();
        for (ShipAssembly.Room each : assembly.rooms()) {
            try {
                geometries.put(each.id(), assemblies.geometry(each));
            } catch (RuntimeException unreadable) {
                // Told among the checks.
            }
        }
        drawn = geometries;
        var inspection = assemblies.inspect(assembly, style, loaded);
        assembly = inspection.assembly();
        check = inspection.check();
        room = room.filter(drawn::containsKey);
        port = port.filter(check.free()::contains);
        aim = null;

        Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
        assemblies.cells(drawn.values()).forEach((at, cell) -> cells.put(at, cell.state()));
        assembly.nets().forEach(net -> net.cells().forEach(cell -> cells.put(cell.at(), cell.state())));
        List<ShipScene.Mark> marks = new ArrayList<>();
        for (ShipAssembly.End end : check.free()) {
            RoomPort placed = drawn.get(end.room()).ports().get(end.port());
            marks.add(new ShipScene.Mark(placed.at().relative(placed.face()), end, placed));
        }
        if (assembly.rooms().isEmpty()) {
            scene.unframe();
        }
        scene.show(cells, marks, assembly.nets().stream().filter(net -> net.type().equals("ae2"))
            .flatMap(net -> net.cells().stream()).map(ShipAssembly.RouteCell::at).toList());
        Map<ShipAssembly.End, RoomPort> terminals = new LinkedHashMap<>();
        drawn.forEach((id, geometry) -> geometry.ports().forEach((key, value) ->
            terminals.put(new ShipAssembly.End(id, key), value)));
        scene.wiring.update(assembly.nets(), terminals);
        scene.focus(scene.wiring.routed());
        scene.picked(room.map(id -> drawn.get(id).bounds()), port);
        scene.refused(Stream.concat(refused.stream(), check.routing().stream().flatMap(failure -> failure.cells().stream())
            .map(at -> new BoundingBox(at.getX(), at.getY(), at.getZ(), at.getX(), at.getY(), at.getZ()))).toList());

        fillRooms();
        fillCard();
        fillChecks();
        fillMass();
        tree.refresh(assembly, drawn, check, room, port);
        BoundingBox whole = BoundingBox.encapsulatingBoxes(drawn.values().stream()
            .map(ShipAssemblies.Geometry::bounds).toList()).orElse(null);
        chrome.summary(whole == null ? Component.translatable(TOKEN + ".summary.empty")
            : Component.translatable(TOKEN + ".summary.line", assembly.rooms().size(), whole.getXSpan(),
                whole.getYSpan(), whole.getZSpan()));
        undo.setActive(!undone.isEmpty());
        save.setActive(!assembly.rooms().isEmpty() && check.problems().isEmpty());
        if (held.isEmpty()) {
            scene.noGhost();
        }
    }

    private void apply(ShipAssembly next, String source) {
        var checked = assemblies.check(next, style, loaded);
        if (!checked.problems().isEmpty()) {
            throw new IllegalArgumentException(checked.problems().getFirst());
        }
        drop();
        change(next, source);
    }

    private void change(ShipAssembly next) {
        if (script.editable(assembly)) {
            change(next, ShipSource.write(next));
        } else {
            refresh();
        }
    }

    private void change(ShipAssembly next, String source) {
        boolean reshaped = next.rooms().size() != assembly.rooms().size();
        undone.push(new State(assembly, script.applied()));
        script.set(source);
        while (undone.size() > HISTORY) {
            undone.removeLast();
        }
        assembly = next;
        refused = List.of();
        refresh();
        if (reshaped && assembly.rooms().size() <= 1) {
            fit();
        }
    }

    // The camera on the whole ship.
    private void fit() {
        BoundingBox.encapsulatingBoxes(drawn.values().stream().map(ShipAssemblies.Geometry::bounds).toList())
            .ifPresent(scene::frame);
    }

    private void refuse(String reason, List<BoundingBox> where) {
        chrome.toast(Component.translatable(TOKEN + ".refused." + reason), EditorChrome.Tone.BAD);
        refused = where;
        layers.set(EditorLayers.Layer.REFUSED, true);
        refresh();
    }

    private void undo() {
        if (!undone.isEmpty() && script.clean()) {
            State previous = undone.pop();
            assembly = previous.assembly();
            script.set(previous.source());
            refused = List.of();
            chrome.settled();
            refresh();
        }
    }

    // ------------------------------------------------------------------------------------------- holding a room

    private void pickUp(ResourceLocation id, CompoundTag knobs) {
        if (!script.editable(assembly)) {
            return;
        }
        if (assembly.rooms().isEmpty()) {
            first(id, knobs);
            return;
        }
        if (port.isPresent()) {
            ShipAssembly.End at = port.get();
            Aim here = aimAt(new Held(id, knobs), Optional.of(at));
            if (here.fitting().size() > 1) {
                chrome.toast(Component.translatable(TOKEN + ".many"), EditorChrome.Tone.BAD);
                return;
            }
            if (!here.fitting().isEmpty()) {
                port = Optional.empty();
                place(here.fitting().getFirst());
                return;
            }
            chrome.toast(Component.translatable(TOKEN + ".held." + here.reason(), ShipLook.title(id)),
                EditorChrome.Tone.BAD);
            return;
        }
        held = Optional.of(new Held(id, knobs));
        turn = 0;
        aim = null;
        room = Optional.empty();
        scene.tool(new Placing());
        refresh();
        chrome.toast(Component.translatable(TOKEN + ".held", ShipLook.title(id)), EditorChrome.Tone.INFO);
    }

    private void drop() {
        held = Optional.empty();
        aim = null;
        scene.tool(null);
        scene.noGhost();
        fillRooms();
    }

    private void place(ShipAssemblies.Snap snap) {
        room = Optional.of(snap.room().id());
        change(ShipEdits.add(assemblies, assembly, snap));
    }

    // Lifts the picked room off the ship to be put somewhere else; Esc puts it back.
    private void lift() {
        if (room.isEmpty() || !script.editable(assembly)) {
            return;
        }
        ShipAssembly.Room picked = find(room.get());
        long joins = assembly.joins().stream().filter(join -> join.first().room().equals(picked.id())
            || join.second().room().equals(picked.id())).count();
        if (joins > 1) {
            chrome.toast(Component.translatable(TOKEN + ".move.held_fast"), EditorChrome.Tone.BAD);
            return;
        }
        if (assembly.rooms().size() == 1) {
            return;
        }
        room = Optional.empty();
        change(ShipEdits.remove(assemblies, assembly, picked.id()));
        held = Optional.of(new Held(picked.pattern(), picked.knobs()));
        turn = 0;
        scene.tool(new Placing());
        refresh();
    }

    private final class Placing implements ShipScene.Tool {
        @Override
        public boolean down(int button) {
            if (button == 1) {
                drop();
                return true;
            }
            if (button != 0 || held.isEmpty()) {
                return false;
            }
            Held hand = held.get();
            if (assembly.rooms().isEmpty()) {
                first(hand.pattern(), hand.knobs());
                drop();
                return true;
            }
            Aim now = aim();
            if (now.fitting().isEmpty()) {
                chrome.toast(reason(hand, now), EditorChrome.Tone.BAD);
                return true;
            }
            ShipAssemblies.Snap snap = now.fitting().get(Math.floorMod(turn, now.fitting().size()));
            boolean again = Screen.hasShiftDown();
            if (!again) {
                drop();
            }
            place(snap);
            return true;
        }
    }

    // Where the held room would go now: the free port under the pointer, or the nearest one it is near.
    private Aim aim() {
        Held hand = held.orElseThrow();
        Optional<ShipAssembly.End> end = scene.hovered().map(ShipScene.Mark::end);
        if (end.isEmpty()) {
            var hover = scene.getLastHoverPosFace();
            Optional<BlockPos> near = hover != null ? Optional.of(hover.pos()) : Optional.empty();
            if (near.isEmpty()) {
                near = scene.groundUnderPointer();
            }
            if (near.isPresent()) {
                BlockPos at = near.get();
                var closest = scene.marks().stream().filter(mark -> mark.at().distSqr(at) < REACH * REACH)
                    .sorted(java.util.Comparator.comparingDouble(mark -> mark.at().distSqr(at))).limit(2).toList();
                if (closest.size() == 2 && closest.getFirst().at().distSqr(at) == closest.getLast().at().distSqr(at)) {
                    return new Aim(Optional.empty(), List.of(), List.of(), "tie");
                }
                end = closest.stream().map(ShipScene.Mark::end).findFirst();
            }
        }
        if (aim != null && aim.end().equals(end)) {
            return aim;
        }
        aim = aimAt(hand, end);
        return aim;
    }

    private Aim aimAt(Held hand, Optional<ShipAssembly.End> end) {
        if (end.isEmpty()) {
            return new Aim(end, List.of(), List.of(), "aim");
        }
        try {
            var candidate = new ShipAssembly.Room(UUID.randomUUID(), hand.pattern(), hand.knobs(), BlockPos.ZERO,
                Rotation.NONE);
            List<ShipAssemblies.Snap> tried = new ArrayList<>();
            for (String id : assemblies.geometry(candidate).ports().keySet()) {
                tried.addAll(assemblies.snap(assembly, end.get(), candidate, id));
            }
            List<ShipAssemblies.Snap> fitting = tried.stream().filter(ShipAssemblies.Snap::fits).toList();
            String reason = !fitting.isEmpty() ? "" : tried.isEmpty() ? "no_port"
                : tried.stream().flatMap(snap -> snap.problems().stream()).anyMatch(problem ->
                    problem.toLowerCase(java.util.Locale.ROOT).contains("overlap")) ? "overlap" : "blocked";
            return new Aim(end, fitting, tried, reason);
        } catch (RuntimeException unreadable) {
            return new Aim(end, List.of(), List.of(), "blocked");
        }
    }

    private Component reason(Held hand, Aim now) {
        if (now.end().isEmpty()) {
            return Component.translatable(TOKEN + ".held." + now.reason());
        }
        RoomPort at = drawn.get(now.end().get().room()).ports().get(now.end().get().port());
        return Component.translatable(TOKEN + ".held." + now.reason(), ShipLook.title(hand.pattern()),
            ShipLook.type(at.type()));
    }

    // The held room's ghost where it would go, or red where it cannot.
    private void showHeld() {
        Held hand = held.orElseThrow();
        if (assembly.rooms().isEmpty()) {
            var alone = new ShipAssembly.Room(UUID.randomUUID(), hand.pattern(), hand.knobs(), BlockPos.ZERO,
                Rotation.values()[Math.floorMod(turn, 4)]);
            ghost(alone, true);
            return;
        }
        Aim now = aim();
        if (!now.fitting().isEmpty()) {
            ghost(now.fitting().get(Math.floorMod(turn, now.fitting().size())).room(), true);
        } else if (!now.tried().isEmpty()) {
            ghost(now.tried().get(Math.floorMod(turn, now.tried().size())).room(), false);
        } else {
            scene.noGhost();
        }
    }

    private void ghost(ShipAssembly.Room placed, boolean fits) {
        try {
            Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
            assemblies.geometry(placed).cells().forEach((at, cell) -> {
                if (!cell.state().isAir()) {
                    cells.put(at, cell.state());
                }
            });
            scene.ghost(cells, fits);
        } catch (RuntimeException unreadable) {
            scene.noGhost();
        }
    }

    // ---------------------------------------------------------------------------------------- the room tray

    private void fillRooms() {
        rooms.clearAllChildren();
        Map<ResourceLocation, Boolean> fits = new LinkedHashMap<>();
        if (port.isPresent()) {
            RoomPort chosen = drawn.get(port.get().room()).ports().get(port.get().port());
            roomsSaying.setText(Component.translatable(TOKEN + ".rooms.fits", ShipLook.type(chosen.type())));
            for (ShipAssemblies.Snap snap : assemblies.candidates(assembly, port.get(), style, loaded)) {
                fits.put(snap.room().pattern(), true);
            }
        } else if (held.isPresent()) {
            roomsSaying.setText(Component.translatable(TOKEN + ".rooms.holding"));
        } else {
            roomsSaying.setText(Component.translatable(assembly.rooms().isEmpty() ? TOKEN + ".rooms.first"
                : TOKEN + ".rooms.pick"));
        }
        for (ResourceLocation id : style.availableModules(loaded)) {
            Button row = roomButton(id, () -> {
                Pattern pattern = Patterns.find(id).orElse(null);
                if (pattern != null) {
                    pickUp(id, Chosen.defaults(pattern.knobs()).save());
                }
            });
            if (held.filter(hand -> hand.pattern().equals(id)).isPresent()) {
                row.addClass("folkways_selected");
            }
            if (port.isPresent() && !fits.containsKey(id)) {
                row.style(style -> style.opacity(0.45f));
            }
            rooms.addChildren(row);
        }
        missingRooms();
    }

    // Rooms of the style that wait on a mod this game lacks, shown dim with what they wait on.
    private void missingRooms() {
        style.moduleRequirements().forEach((id, mods) -> {
            List<String> missing = Stream.concat(style.requires().stream(), mods.stream())
                .filter(loaded.negate()).distinct().toList();
            if (!missing.isEmpty()) {
                Button row = roomButton(id, () -> { });
                row.setActive(false);
                row.style(style -> style.tooltips(Component.translatable(TOKEN + ".needs_mods",
                    String.join(", ", missing.stream().map(mod -> ShipLook.mod(mod).getString()).toList()))));
                rooms.addChildren(row);
            }
        });
    }

    private Button roomButton(ResourceLocation id, Runnable pressed) {
        Button row = EditorRail.entry(ShipLook.icon(id), ShipLook.title(id), pressed);
        Tokens.name(row, TOKEN + ".room." + Tokens.of(id));
        return row;
    }

    private void first(ResourceLocation id, CompoundTag knobs) {
        var placed = new ShipAssembly.Room(UUID.randomUUID(), id, knobs, BlockPos.ZERO,
            Rotation.values()[Math.floorMod(turn, 4)]);
        room = Optional.of(placed.id());
        change(new ShipAssembly(List.of(placed), List.of()));
        fit();
    }

    // ------------------------------------------------------------------------------------------ the inspector

    private void fillCard() {
        card.clearAllChildren();
        if (room.isEmpty()) {
            inspector.title(Component.translatable(TOKEN + ".card"));
            card.addChildren(Rows.note(Component.translatable(assembly.rooms().isEmpty()
                ? TOKEN + ".card.empty" : TOKEN + ".card.pick")));
            outline();
            deeper();
            return;
        }
        ShipAssembly.Room picked = find(room.get());
        ShipAssemblies.Geometry geometry = drawn.get(picked.id());
        inspector.title(ShipLook.title(picked.pattern()));
        UIElement head = Rows.row();
        head.addChildren(Rows.icon(ShipLook.icon(picked.pattern())),
            Rows.name(ShipLook.title(picked.pattern()).copy().withStyle(net.minecraft.ChatFormatting.BOLD)));
        card.addChildren(head, Rows.note(Component.translatable(TOKEN + ".size", geometry.bounds().getXSpan(),
            geometry.bounds().getYSpan(), geometry.bounds().getZSpan())));
        Pattern pattern = Patterns.find(picked.pattern()).orElse(null);
        if (pattern != null && !pattern.knobs().settings().isEmpty()) {
            card.addChildren(EditorRail.section(Component.translatable(TOKEN + ".knobs")));
            Chosen knobs = Chosen.load(pattern.knobs(), picked.knobs());
            for (Schema.Setting setting : pattern.knobs().settings()) {
                card.addChildren(knobRow(picked, setting, knobs));
            }
        }
        Button turnButton = new Button().setText(Component.translatable(TOKEN + ".turn"));
        Tokens.name(turnButton, TOKEN + ".turn");
        List<ShipAssemblies.Snap> ways = ShipEdits.turns(assemblies, assembly, picked.id());
        boolean alone = assembly.rooms().size() == 1;
        turnButton.setActive(alone || ways.size() > 1);
        turnButton.setOnClick(event -> turn(picked, ways));
        turnButton.style(style -> style.tooltips(Component.literal("R")));
        Button move = new Button().setText(Component.translatable(TOKEN + ".move"));
        Tokens.name(move, TOKEN + ".move");
        move.setActive(!alone);
        move.setOnClick(event -> lift());
        move.style(style -> style.tooltips(Component.literal("G")));
        Button remove = new Button().setText(Component.translatable(TOKEN + ".remove"));
        Tokens.name(remove, TOKEN + ".remove");
        remove.addClass("folkways_danger");
        remove.setOnClick(event -> remove(picked.id()));
        remove.style(style -> style.tooltips(Component.literal("Del")));
        card.addChildren(Rows.actions(turnButton, move, remove));
        fillPorts(picked.id());
        deeper();
    }

    private void remove(UUID id) {
        room = Optional.empty();
        change(ShipEdits.remove(assemblies, assembly, id));
    }

    // The checks and the mass, a press away; the line itself says whether anything is wrong.
    private void deeper() {
        if (assembly.rooms().isEmpty()) {
            return;
        }
        int issues = check.hints().size() + check.routing().size() + check.clashes().size()
            + check.problems().size();
        Button open = new Button().setText(issues == 0 ? Component.translatable(TOKEN + ".checks.ready")
            : Component.translatable(TOKEN + ".checks.count", issues));
        open.addClass(issues == 0 ? "folkways_chosen" : "folkways_danger");
        Tokens.name(open, TOKEN + ".checks");
        open.setOnClick(event -> toggle(checkWindow));
        Button weigh = new Button().setText(Component.translatable(TOKEN + ".mass"));
        Tokens.name(weigh, TOKEN + ".mass");
        weigh.setActive(scene.balance().isPresent());
        weigh.setOnClick(event -> {
            toggle(massWindow);
            layers.set(EditorLayers.Layer.BALANCE, massWindow.isOpen());
        });
        card.addChildren(EditorRail.section(Component.translatable(TOKEN + ".more")), Rows.actions(open, weigh));
    }

    private void outline() {
        if (assembly.rooms().isEmpty()) {
            return;
        }
        card.addChildren(EditorRail.section(Component.translatable(TOKEN + ".onboard", assembly.rooms().size())));
        int number = 0;
        for (ShipAssembly.Room placed : assembly.rooms()) {
            number++;
            Component label = Component.literal(number + "  ").append(ShipLook.title(placed.pattern()));
            Button row = EditorRail.entry(ShipLook.icon(placed.pattern()), label, () -> focus(placed.id()));
            Tokens.name(row, TOKEN + ".placed." + number);
            row.setActive(drawn.containsKey(placed.id()));
            card.addChildren(row);
        }
    }

    // The picked room's ports, free or joined and to what; a free one is picked as in the view.
    private void fillPorts(UUID id) {
        ShipAssemblies.Geometry geometry = drawn.get(id);
        card.addChildren(EditorRail.section(Component.translatable(TOKEN + ".ports.title")));
        for (var entry : geometry.ports().entrySet()) {
            ShipAssembly.End end = new ShipAssembly.End(id, entry.getKey());
            Optional<ShipAssembly.End> other = assembly.joins().stream()
                .filter(join -> join.first().equals(end) || join.second().equals(end))
                .map(join -> join.first().equals(end) ? join.second() : join.first()).findFirst();
            boolean free = check.free().contains(end);
            Component state = other.<Component>map(far -> Component.translatable(TOKEN + ".ports.joined",
                    ShipLook.title(find(far.room()).pattern())))
                .orElse(Component.translatable(TOKEN + ".ports.free"));
            Component text = Component.translatable(TOKEN + ".port.state", ShipLook.type(entry.getValue().type()),
                state);
            Button row = line(text, ShipLook.typeColor(entry.getValue().type()), () -> {
                if (free) {
                    port = Optional.of(end);
                    room = Optional.empty();
                    refresh();
                } else {
                    other.ifPresent(far -> focus(far.room()));
                }
            });
            Tokens.name(row, TOKEN + ".port." + entry.getKey());
            card.addChildren(row);
        }
    }

    private UIElement knobRow(ShipAssembly.Room picked, Schema.Setting setting, Chosen knobs) {
        UIElement row = Rows.row();
        row.layout(layout -> layout.height(18));
        row.addChildren(Rows.name(ShipLook.knob(picked.pattern(), setting)));
        switch (setting) {
            case Schema.Setting.Count count -> {
                int now = knobs.count(count.key());
                Button less = step("-", now > count.min(), () -> retune(picked, tag ->
                    tag.putInt(count.key(), now - 1)));
                Button more = step("+", now < count.max(), () -> retune(picked, tag ->
                    tag.putInt(count.key(), now + 1)));
                Tokens.name(less, TOKEN + ".knob." + count.key() + ".less");
                Tokens.name(more, TOKEN + ".knob." + count.key() + ".more");
                Label value = Rows.value(Component.literal(Integer.toString(now)));
                value.layout(layout -> layout.width(16).flexShrink(0));
                value.textStyle(style -> style.textAlignHorizontal(
                    com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal.CENTER));
                row.addChildren(less, value, more);
            }
            case Schema.Setting.Flag flag -> {
                Toggle box = new Toggle().noText();
                box.setOn(knobs.flag(flag.key()), false);
                box.setOnToggleChanged(on -> retune(picked, tag -> tag.putBoolean(flag.key(), on)));
                box.layout(layout -> layout.flexShrink(0));
                Tokens.name(box, TOKEN + ".knob." + flag.key());
                row.addChildren(box);
            }
            case Schema.Setting.Choice choice -> row.addChildren(others(picked, choice));
            case Schema.Setting.Items items -> row.addChildren(others(picked, items));
        }
        return row;
    }

    // A choice or a list of items, with the pickers the drawing page uses; each pick is tried on the ship at once.
    private UIElement others(ShipAssembly.Room picked, Schema.Setting setting) {
        Pattern pattern = Patterns.find(picked.pattern()).orElseThrow();
        KnobValues values = KnobValues.restore(pattern.knobs(), picked.knobs());
        UIElement control = DistrictKnobs.control(setting, pattern.face(), values,
            () -> retune(picked, tag -> {
                CompoundTag saved = values.save(pattern.knobs());
                tag.getAllKeys().clear();
                tag.merge(saved);
            }), opened -> { });
        Tokens.name(control, TOKEN + ".knob." + setting.key());
        return control;
    }

    private static Button step(String sign, boolean active, Runnable pressed) {
        Button press = new Button().setText(Component.literal(sign));
        press.layout(layout -> layout.width(14).height(14).flexShrink(0).paddingAll(0));
        press.setActive(active);
        press.setOnClick(event -> pressed.run());
        return press;
    }

    private void retune(ShipAssembly.Room picked, java.util.function.Consumer<CompoundTag> turned) {
        CompoundTag knobs = picked.knobs().copy();
        turned.accept(knobs);
        try {
            switch (ShipEdits.retune(assemblies, assembly, picked.id(), knobs)) {
                case ShipEdits.Done done -> change(done.assembly());
                case ShipEdits.Refused why -> refuse(why.reason(), why.where());
            }
        } catch (RuntimeException failed) {
            refuse("drawing", List.of());
        }
    }

    // A room on one join cycles through the ways it fits there; a lone room turns where it stands.
    private void turn(ShipAssembly.Room picked, List<ShipAssemblies.Snap> ways) {
        if (assembly.rooms().size() == 1) {
            change(new ShipAssembly(List.of(new ShipAssembly.Room(picked.id(), picked.pattern(), picked.knobs(),
                picked.origin(), picked.rotation().getRotated(Rotation.CLOCKWISE_90))), List.of()));
            return;
        }
        if (ways.size() < 2) {
            return;
        }
        ShipAssembly.Join join = assembly.joins().stream().filter(each -> each.first().room().equals(picked.id())
            || each.second().room().equals(picked.id())).findFirst().orElseThrow();
        int at = 0;
        for (int index = 0; index < ways.size(); index++) {
            var way = ways.get(index);
            if (way.room().rotation() == picked.rotation() && way.room().origin().equals(picked.origin())
                    && way.join().equals(join)) {
                at = index;
            }
        }
        change(ShipEdits.place(assemblies, assembly, ways.get((at + 1) % ways.size())));
    }

    // ------------------------------------------------------------------------------------- checks and mass

    private void fillChecks() {
        checks.clearAllChildren();
        if (assembly.rooms().isEmpty()) {
            checks.addChildren(Rows.note(Component.translatable(TOKEN + ".check.empty")));
            return;
        }
        for (var hint : check.hints()) {
            var free = drawn.get(hint.end().room()).ports().get(hint.end().port());
            checks.addChildren(line(Component.translatable(TOKEN + ".check." + hint.reason(),
                ShipLook.title(find(hint.end().room()).pattern()), ShipLook.type(free.type())),
                ShipLook.LACK, () -> focus(hint.end().room())));
        }
        for (ShipAssemblies.Clash clash : check.clashes()) {
            checks.addChildren(line(Component.translatable(TOKEN + ".check.overlap",
                ShipLook.title(find(clash.first()).pattern()), ShipLook.title(find(clash.second()).pattern())),
                ShipLook.CLASH, () -> focus(clash.first())));
        }
        for (ShipAssembly.Room each : assembly.rooms()) {
            List<String> required = style.moduleRequirements().getOrDefault(each.pattern(), List.of());
            List<String> missing = Stream.concat(style.requires().stream(), required.stream())
                .filter(loaded.negate()).distinct().toList();
            if (!missing.isEmpty()) {
                checks.addChildren(line(Component.translatable(TOKEN + ".check.mods", ShipLook.title(each.pattern()),
                    String.join(", ", missing.stream().map(mod -> ShipLook.mod(mod).getString()).toList())),
                    ShipLook.CLASH, () -> focus(each.id())));
            }
            if (!drawn.containsKey(each.id())) {
                checks.addChildren(line(Component.translatable(TOKEN + ".check.broken",
                    ShipLook.title(each.pattern())), ShipLook.CLASH, () -> { }));
            }
        }
        for (var failure : check.routing()) {
            var net = assembly.nets().stream().filter(each -> each.id().equals(failure.net())).findFirst();
            checks.addChildren(line(Component.translatable(TOKEN + ".check.routing." + failure.reason(),
                net.map(each -> ShipLook.type(each.type())).orElse(Component.empty())), ShipLook.CLASH, () -> {
                    layers.set(EditorLayers.Layer.REFUSED, true);
                    layers.set(EditorLayers.Layer.WIRING, true);
                }));
        }
        if (check.hints().isEmpty() && check.routing().isEmpty() && check.problems().isEmpty()) {
            checks.addChildren(line(Component.translatable(TOKEN + ".check.ready"), ShipLook.GOOD, () -> { }));
        }
        checks.addChildren(EditorRail.section(Component.translatable(TOKEN + ".summary")));
        checks.addChildren(Rows.note(Component.translatable(TOKEN + ".check.free", check.free().size())));
        BoundingBox whole = BoundingBox.encapsulatingBoxes(drawn.values().stream()
            .map(ShipAssemblies.Geometry::bounds).toList()).orElse(null);
        if (whole != null) {
            checks.addChildren(Rows.note(Component.translatable(TOKEN + ".check.whole", whole.getXSpan(),
                whole.getYSpan(), whole.getZSpan(), assemblies.cells(drawn.values()).values().stream()
                    .filter(cell -> !cell.state().isAir()).count())));
        }
    }

    // Sable's own block masses; without Sable nothing is told rather than a guess.
    private void fillMass() {
        mass.clearAllChildren();
        BoundingBox whole = BoundingBox.encapsulatingBoxes(drawn.values().stream()
            .map(ShipAssemblies.Geometry::bounds).toList()).orElse(null);
        var balance = scene.balance();
        if (whole == null || balance.isEmpty()) {
            mass.addChildren(Rows.note(Component.translatable(TOKEN + ".mass.none")));
            return;
        }
        net.minecraft.world.phys.Vec3 middle = new net.minecraft.world.phys.Vec3(
            (whole.minX() + whole.maxX() + 1) / 2.0, (whole.minY() + whole.maxY() + 1) / 2.0,
            (whole.minZ() + whole.maxZ() + 1) / 2.0);
        mass.addChildren(Rows.note(Component.translatable(TOKEN + ".check.mass",
            String.format(java.util.Locale.ROOT, "%.0f", balance.get().mass()))));
        mass.addChildren(Rows.note(Component.translatable(TOKEN + ".check.balance",
            String.format(java.util.Locale.ROOT, "%.1f", balance.get().centre().distanceTo(middle)))));
        mass.addChildren(Rows.note(Component.translatable(TOKEN + ".mass.cross")));
    }

    private Button line(Component text, int color, Runnable pressed) {
        Button row = new Button().noText();
        row.addClass("folkways_nav");
        row.layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100).heightAuto()
            .minHeight(12).flexShrink(0).alignItems(AlignItems.CENTER).gapAll(4).paddingAll(1));
        UIElement dot = new UIElement().layout(layout -> layout.width(4).height(4).flexShrink(0))
            .style(style -> style.background(new ColorRectTexture(0xFF000000 | color)));
        Label words = Rows.text(text);
        words.layout(layout -> layout.flexGrow(1).flexShrink(1).widthAuto());
        row.addChildren(dot, words);
        row.setOnClick(event -> pressed.run());
        return row;
    }

    private void focus(UUID id) {
        room = Optional.of(id);
        port = Optional.empty();
        ShipAssemblies.Geometry geometry = drawn.get(id);
        if (geometry != null) {
            scene.frame(geometry.bounds());
        }
        inspector.open();
        refresh();
    }

    // ----------------------------------------------------------------------------------------------- the scene

    private void clicked(BlockPos at) {
        Optional<ShipScene.Mark> mark = scene.mark(at);
        if (mark.isPresent()) {
            port = port.equals(Optional.of(mark.get().end())) ? Optional.empty() : Optional.of(mark.get().end());
            room = Optional.empty();
        } else {
            var matches = drawn.values().stream().filter(geometry -> geometry.cells().containsKey(at)
                && !geometry.cells().get(at).state().isAir()).toList();
            if (matches.isEmpty()) {
                matches = drawn.values().stream().filter(geometry -> geometry.bounds().isInside(at)).toList();
            }
            if (matches.size() > 1) {
                chrome.toast(Component.translatable(TOKEN + ".shared"), EditorChrome.Tone.BAD);
                tree.window.open();
                return;
            }
            port = Optional.empty();
            room = matches.stream().map(geometry -> geometry.room().id()).findFirst();
            if (room.isPresent()) {
                inspector.open();
            }
        }
        refused = List.of();
        refresh();
    }

    private Optional<ShipScene.Mark> shown = Optional.empty();
    private Component said = Component.empty();

    // The port under the pointer says what it is; a held room follows the pointer and says why it cannot go.
    private void hover() {
        if (held.isPresent()) {
            showHeld();
            Component why = assembly.rooms().isEmpty() ? Component.empty()
                : aim().fitting().isEmpty() ? reason(held.get(), aim()) : Component.empty();
            if (!why.equals(said)) {
                said = why;
                ShipScene.tip(scene, why);
            }
            return;
        }
        Optional<ShipScene.Mark> now = scene.hovered();
        if (now.equals(shown) && said.getString().isEmpty()) {
            return;
        }
        shown = now;
        said = Component.empty();
        ShipScene.tip(scene, now.<Component>map(mark -> Component.translatable(TOKEN + ".port",
            ShipLook.title(find(mark.end().room()).pattern()), ShipLook.type(mark.port().type())))
            .orElse(Component.empty()));
    }

    // ----------------------------------------------------------------------------------------------- the keys

    private final class Keys implements EditorSpace.Keys {
        @Override
        public void fit() {
            ShipEditor.this.fit();
        }

        @Override
        public void undo() {
            ShipEditor.this.undo();
        }

        @Override
        public boolean holding() {
            return held.isPresent();
        }

        @Override
        public boolean pressed(int keyCode, int modifiers) {
            switch (keyCode) {
                case InputConstants.KEY_ESCAPE -> {
                    if (held.isPresent()) {
                        drop();
                        refresh();
                        return true;
                    }
                    if (room.isPresent() || port.isPresent()) {
                        unpick();
                        return true;
                    }
                    return false;
                }
                case InputConstants.KEY_R -> {
                    if (held.isPresent()) {
                        turn++;
                        return true;
                    }
                    room.ifPresent(id -> turn(find(id), ShipEdits.turns(assemblies, assembly, id)));
                    return room.isPresent();
                }
                case InputConstants.KEY_G -> {
                    lift();
                    return true;
                }
                case InputConstants.KEY_DELETE, InputConstants.KEY_BACKSPACE -> {
                    room.ifPresent(ShipEditor.this::remove);
                    return room.isPresent();
                }
                case InputConstants.KEY_TAB -> {
                    toggle(tray);
                    return true;
                }
                default -> {
                    return false;
                }
            }
        }
    }

    // ----------------------------------------------------------------------------------------------- saving

    private void save() {
        if (!script.clean()) {
            return;
        }
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        Optional<UUID> colony = Books.heldColony(player);
        if (colony.isEmpty()) {
            chrome.toast(Component.translatable(TOKEN + ".no_book"), EditorChrome.Tone.BAD);
            return;
        }
        String named = name.getValue().isBlank() ? target.name() : name.getValue().trim();
        Optional<UUID> building = target instanceof Built built ? Optional.of(built.building()) : Optional.empty();
        boolean replace = target instanceof Shelved shelved && shelved.name().equals(named);
        PacketDistributor.sendToServer(new ShipEditorPackets.Save(colony.get(), named, assembly.save(), building,
            replace));
        close();
    }

    private ShipAssembly.Room find(UUID id) {
        return assembly.rooms().stream().filter(each -> each.id().equals(id)).findFirst().orElseThrow();
    }
}

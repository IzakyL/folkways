package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.mojang.blaze3d.platform.InputConstants;
import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.front.client.Overhead;
import io.github.izakyl.folkways.core.front.ui.screen.DeskTextures;
import net.minecraft.client.gui.screens.Screen;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import io.github.izakyl.folkways.core.build.ShipEditorPackets;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Draft;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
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
 * The airship editor: the ship turns in a scene of its own between the rooms that fit where the player points and
 * the room picked, with what the ship still lacks under it. Nothing is built until it is saved: as a blueprint, or
 * as an order to change a ship already built.
 */
@OnlyIn(Dist.CLIENT)
public final class ShipEditor {

    static final String ID = "folkways_ship_editor";
    static final String TOKEN = ShipLook.TOKEN;
    private static final float SIDE = 132f;
    private static final float CARD = 150f;
    private static final float EDGE = 6f;
    /** How far down the game's toasts (a tutorial's, an advancement's) reach from the top right. */
    private static final float TOASTS = 36f;
    // How close to the window's edge, in screen pixels, the pointer pans the camera.
    private static final double EDGE_PAN = 3.0;
    // The ship's space: a dusk sky, so the blocks and the port plugs read against it.
    private static final int SKY = 0xFF2A3540;
    private static final int HISTORY = 40;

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

    private final ShipAssemblies assemblies = new ShipAssemblies();
    private final Predicate<String> loaded = ModList.get()::isLoaded;
    private final Target target;
    private final ShipStyle style;
    private final Deque<ShipAssembly> undone = new ArrayDeque<>();
    private ShipAssembly assembly;

    private Optional<UUID> room = Optional.empty();
    private Optional<ShipAssembly.End> port = Optional.empty();
    private Component status = Component.empty();
    private List<BoundingBox> refused = List.of();
    private Map<UUID, ShipAssemblies.Geometry> drawn = Map.of();
    private ShipAssemblies.Check check = new ShipAssemblies.Check(List.of(), List.of(), List.of());

    private final ShipScene scene = new ShipScene();
    private final UIElement rooms = Rows.page();
    private final Label roomsSaying = Rows.note(Component.empty());
    private final UIElement card = Rows.page();
    private final UIElement checks = Rows.page();
    private final Label told = Rows.text(Component.empty());
    private final TextField name = new TextField();
    private final Button undo = new Button();
    private final Button save = new Button();
    private UIElement toldPlate;
    private Dialog picker;

    private ShipEditor(ShipAssembly assembly, Target target, ShipStyle style) {
        this.assembly = assembly;
        this.target = target;
        this.style = style;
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
        var editor = new ShipEditor(assembly, target, style.get());
        Component title = Component.translatable(TOKEN + (target instanceof Built ? ".title.edit" : ".title"));
        UIElement root = editor.build(title);
        ModularUI ui = new ModularUI(UI.of(root, List.of(
            StylesheetManager.INSTANCE.getStylesheetSafe(StylesheetManager.MC),
            StylesheetManager.INSTANCE.getStylesheetSafe(
                ResourceLocation.fromNamespaceAndPath("folkways_core", "lss/desk.lss"))),
            screen -> screen), minecraft.player);
        minecraft.setScreen(new Space(ui, title, minecraft.screen, editor));
    }

    // ------------------------------------------------------------------------------------------------- layout

    /**
     * The whole screen is the ship's own space, flown over as the view from above is; what the editor holds keeps
     * to the edges on plates of their own: the rooms down the left, the room picked and the checks down the right,
     * the name and what to do with the ship along the top, and what was refused and the keys along the bottom.
     */
    private UIElement build(Component title) {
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

        Label named = Rows.name(title.copy().withStyle(net.minecraft.ChatFormatting.BOLD));
        named.layout(layout -> layout.flexGrow(0).flexShrink(0).heightAuto());
        name.setValue(target.name(), false);
        name.setTextRegexValidator("[^\\\\:*?\"<>|]{0,64}");
        name.layout(layout -> layout.widthPercent(100).flexShrink(0));
        name.textFieldStyle(style -> style.placeholder(Component.translatable(TOKEN + ".name")));
        Tokens.name(name, TOKEN + ".name");
        Button fit = new Button().setText(Component.translatable(TOKEN + ".fit"));
        Tokens.name(fit, TOKEN + ".fit");
        fit.setOnClick(event -> fit());
        undo.setText(Component.translatable(TOKEN + ".undo"));
        undo.setOnClick(event -> undo());
        Tokens.name(undo, TOKEN + ".undo");
        save.setText(Component.translatable(TOKEN + (target instanceof Built ? ".order" : ".save")));
        save.setOnClick(event -> save());
        Tokens.name(save, TOKEN + ".save");
        Button leave = new Button().setText(Component.translatable(TOKEN + ".leave"));
        Tokens.name(leave, TOKEN + ".leave");
        leave.setOnClick(event -> close());

        UIElement left = side().layout(layout -> layout.left(EDGE).top(EDGE).width(SIDE));
        ScrollerView roomList = Rows.fills(Rows.box());
        rooms.layout(layout -> layout.gapAll(1));
        roomList.addScrollViewChild(rooms);
        left.addChildren(named, Rows.heading(Component.translatable(TOKEN + ".rooms")), roomsSaying, roomList, legend());

        // Clear of the game's toasts, which show at the top right.
        UIElement right = side().layout(layout -> layout.right(EDGE).top(TOASTS).width(CARD));
        ScrollerView cardBox = Rows.fills(Rows.box());
        UIElement inside = Rows.page();
        card.layout(layout -> layout.gapAll(2));
        checks.layout(layout -> layout.gapAll(1));
        inside.addChildren(card, Rows.heading(Component.translatable(TOKEN + ".checks")), checks);
        cardBox.addScrollViewChild(inside);
        right.addChildren(cardBox, name, Rows.actions(fit, undo), Rows.actions(leave, save));

        UIElement foot = new UIElement().layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE)
            .left(SIDE + 2 * EDGE).right(CARD + 2 * EDGE).bottom(EDGE).flexDirection(FlexDirection.COLUMN)
            .gapAll(2));
        foot.setAllowHitTest(false);
        toldPlate = bar();
        toldPlate.addChildren(told);
        Label how = Rows.note(Component.translatable(TOKEN + ".how"));
        how.textStyle(style -> style.textAlignHorizontal(com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal.CENTER));
        UIElement keys = bar();
        keys.addChildren(how);
        foot.addChildren(toldPlate, keys);

        root.addChildren(scene, left, right, foot);
        root.addEventListener(UIEvents.TICK, event -> hover());
        refresh();
        return root;
    }

    // Something of the editor's, standing on its own plate over the ship's space.
    private static UIElement plate() {
        return new UIElement().layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE).paddingAll(4))
            .style(style -> style.background(new ColorRectTexture(Inks.PLATE)));
    }

    // A column down a side, from the top to the bottom of the screen.
    private static UIElement side() {
        return plate().layout(layout -> layout.bottom(EDGE).flexDirection(FlexDirection.COLUMN).minHeight(0)
            .gapAll(3));
    }

    // A line along the bottom, between the two sides.
    private static UIElement bar() {
        return new UIElement().layout(layout -> layout.widthPercent(100).paddingAll(3))
            .style(style -> style.background(new ColorRectTexture(Inks.PLATE)));
    }

    private void close() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof Space space && space.editor == this) {
            space.onClose();
        }
    }

    private void unpick() {
        if (room.isEmpty() && port.isEmpty()) {
            return;
        }
        room = Optional.empty();
        port = Optional.empty();
        status = Component.empty();
        refused = List.of();
        refresh();
    }

    /** Whether the name is being typed in, when the keys are the field's rather than the camera's. */
    private boolean typing(ModularUI ui) {
        return ui.getFocusedElement() instanceof TextField;
    }

    /**
     * The screen the ship's space is: the game's own keys fly its camera, as they fly the view from above, unless the
     * name is being typed; Escape goes back to where the editor was opened from.
     */
    private static final class Space extends ModularUIScreen {

        private final Screen parent;
        private final ShipEditor editor;
        private long last = -1;

        private Space(ModularUI ui, Component title, Screen parent, ShipEditor editor) {
            super(ui, title);
            this.parent = parent;
            this.editor = editor;
        }

        @Override
        public void render(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            long now = System.nanoTime();
            double seconds = last < 0 ? 0 : Math.min(0.1, (now - last) / 1e9);
            last = now;
            if (!editor.typing(modularUI)) {
                fly(seconds);
            }
            super.render(graphics, mouseX, mouseY, partialTick);
        }

        private void fly(double seconds) {
            var options = minecraft.options;
            long handle = minecraft.getWindow().getWindow();
            double ahead;
            double aside;
            if (Overhead.edgeScroll()) {
                var window = minecraft.getWindow();
                double x = minecraft.mouseHandler.xpos();
                double y = minecraft.mouseHandler.ypos();
                boolean inside = minecraft.isWindowActive() && x >= 0 && y >= 0
                    && x < window.getScreenWidth() && y < window.getScreenHeight();
                ahead = (key(handle, InputConstants.KEY_UP) || inside && y < EDGE_PAN ? 1 : 0)
                    - (key(handle, InputConstants.KEY_DOWN) || inside && y >= window.getScreenHeight() - EDGE_PAN
                    ? 1 : 0);
                aside = (key(handle, InputConstants.KEY_RIGHT) || inside && x >= window.getScreenWidth() - EDGE_PAN
                    ? 1 : 0) - (key(handle, InputConstants.KEY_LEFT) || inside && x < EDGE_PAN ? 1 : 0);
            } else {
                ahead = (held(handle, options.keyUp) ? 1 : 0) - (held(handle, options.keyDown) ? 1 : 0);
                aside = (held(handle, options.keyRight) ? 1 : 0) - (held(handle, options.keyLeft) ? 1 : 0);
            }
            double climb = (held(handle, options.keyJump) ? 1 : 0) - (held(handle, options.keyShift) ? 1 : 0);
            editor.scene.fly(ahead, aside, climb, seconds);
        }

        private static boolean held(long handle, net.minecraft.client.KeyMapping mapping) {
            return Overhead.held(mapping);
        }

        private static boolean key(long handle, int code) {
            return code > 0 && InputConstants.isKeyDown(handle, code);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!editor.typing(modularUI)) {
                if (keyCode == InputConstants.KEY_F) {
                    editor.fit();
                    return true;
                }
                if (keyCode == InputConstants.KEY_Z && hasControlDown()) {
                    editor.undo();
                    return true;
                }
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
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
        public void renderBackground(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY,
                float partialTick) {
            // The ship's space covers the whole screen; the world behind it is not dimmed for nothing.
        }

        @Override
        public void onClose() {
            minecraft.setScreen(parent);
        }
    }

    private static UIElement legend() {
        UIElement legend = Rows.page();
        legend.layout(layout -> layout.gapAll(1).flexShrink(0));
        legend.addChildren(Rows.group(Component.translatable(TOKEN + ".legend")));
        for (String type : ShipLook.TYPE_ORDER) {
            legend.addChildren(swatch(ShipLook.typeColor(type), ShipLook.type(type)));
        }
        return legend;
    }

    private static UIElement swatch(int color, Component text) {
        UIElement chip = new UIElement().layout(layout -> layout.width(8).height(8).flexShrink(0))
            .style(style -> style.background(new ColorRectTexture(0xFF000000 | color)));
        Label label = Rows.value(text);
        label.textStyle(style -> style.textColor(Inks.QUIET));
        return Rows.strip().layout(layout -> layout.height(11).gapAll(4)).addChildren(chip, label);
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
        scene.picked(room.map(id -> drawn.get(id).bounds()), port);
        scene.refused(Stream.concat(refused.stream(), check.routing().stream().flatMap(failure -> failure.cells().stream())
            .map(at -> new BoundingBox(at.getX(), at.getY(), at.getZ(), at.getX(), at.getY(), at.getZ()))).toList());

        fillRooms();
        fillCard();
        fillChecks();
        told.setText(status);
        told.textStyle(style -> style.textColor(Inks.BAD));
        if (toldPlate != null) {
            toldPlate.setDisplay(!status.getString().isEmpty());
        }
        undo.setActive(!undone.isEmpty());
        save.setActive(!assembly.rooms().isEmpty() && check.problems().isEmpty());
    }

    private void change(ShipAssembly next) {
        boolean reshaped = next.rooms().size() != assembly.rooms().size();
        undone.push(assembly);
        while (undone.size() > HISTORY) {
            undone.removeLast();
        }
        assembly = next;
        status = Component.empty();
        refused = List.of();
        refresh();
        if (reshaped) {
            fit();
        }
    }

    // The camera on the whole ship.
    private void fit() {
        BoundingBox.encapsulatingBoxes(drawn.values().stream().map(ShipAssemblies.Geometry::bounds).toList())
            .ifPresent(scene::frame);
    }

    private void refuse(String reason, List<BoundingBox> where) {
        status = Component.translatable(TOKEN + ".refused." + reason);
        refused = where;
        refresh();
    }

    private void undo() {
        if (!undone.isEmpty()) {
            assembly = undone.pop();
            status = Component.empty();
            refused = List.of();
            refresh();
            fit();
        }
    }

    // ---------------------------------------------------------------------------------------- the room list

    private void fillRooms() {
        rooms.clearAllChildren();
        if (assembly.rooms().isEmpty()) {
            roomsSaying.setText(Component.translatable(TOKEN + ".rooms.first"));
            for (ResourceLocation id : style.availableModules(loaded)) {
                rooms.addChildren(roomButton(id, () -> first(id)));
            }
            missingRooms();
            return;
        }
        if (port.isEmpty() && room.isPresent()) {
            fillPorts(room.get());
            return;
        }
        if (port.isEmpty()) {
            roomsSaying.setText(Component.translatable(TOKEN + ".rooms.pick_port"));
            missingRooms();
            return;
        }
        RoomPort chosen = drawn.get(port.get().room()).ports().get(port.get().port());
        roomsSaying.setText(Component.translatable(TOKEN + ".rooms.fits", ShipLook.type(chosen.type())));
        Map<ResourceLocation, ShipAssemblies.Snap> fitting = new LinkedHashMap<>();
        for (ShipAssemblies.Snap snap : assemblies.candidates(assembly, port.get(), style, loaded)) {
            fitting.putIfAbsent(snap.room().pattern(), snap);
        }
        if (fitting.isEmpty()) {
            rooms.addChildren(Rows.note(Component.translatable(TOKEN + ".rooms.none")));
        }
        fitting.forEach((id, snap) -> rooms.addChildren(roomButton(id, () -> {
            port = Optional.empty();
            room = Optional.of(snap.room().id());
            change(ShipEdits.add(assemblies, assembly, snap));
        })));
    }

    // The picked room's ports, free or joined and to what; a free one is picked as in the view.
    private void fillPorts(UUID id) {
        ShipAssembly.Room picked = find(id);
        ShipAssemblies.Geometry geometry = drawn.get(id);
        roomsSaying.setText(Component.translatable(TOKEN + ".ports", ShipLook.title(picked.pattern())));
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
            rooms.addChildren(row);
        }
        rooms.addChildren(Rows.note(Component.translatable(TOKEN + ".ports.hint")));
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
        Button row = new Button().noText();
        Tokens.name(row, TOKEN + ".room." + Tokens.of(id));
        row.layout(layout -> layout.flexDirection(FlexDirection.ROW).widthPercent(100).height(Rows.ROW_HEIGHT)
            .flexShrink(0).alignItems(AlignItems.CENTER).gapAll(Rows.GAP - 1).paddingAll(1));
        row.addClass("folkways_nav");
        row.setOverflowVisible(false);
        row.addChildren(Rows.icon(ShipLook.icon(id)), Rows.name(ShipLook.title(id)));
        row.setOnClick(event -> pressed.run());
        return row;
    }

    private void first(ResourceLocation id) {
        Pattern pattern = Patterns.find(id).orElse(null);
        if (pattern == null) {
            return;
        }
        var placed = new ShipAssembly.Room(UUID.randomUUID(), id, Chosen.defaults(pattern.knobs()).save(),
            BlockPos.ZERO, Rotation.NONE);
        room = Optional.of(placed.id());
        change(new ShipAssembly(List.of(placed), List.of()));
    }

    // ------------------------------------------------------------------------------------------ the room card

    private void fillCard() {
        card.clearAllChildren();
        if (room.isEmpty()) {
            card.addChildren(Rows.note(Component.translatable(assembly.rooms().isEmpty()
                ? TOKEN + ".card.empty" : TOKEN + ".card.pick")));
            return;
        }
        ShipAssembly.Room picked = find(room.get());
        ShipAssemblies.Geometry geometry = drawn.get(picked.id());
        UIElement head = Rows.row();
        head.addChildren(Rows.icon(ShipLook.icon(picked.pattern())),
            Rows.name(ShipLook.title(picked.pattern()).copy().withStyle(net.minecraft.ChatFormatting.BOLD)));
        card.addChildren(head, Rows.note(Component.translatable(TOKEN + ".size", geometry.bounds().getXSpan(),
            geometry.bounds().getYSpan(), geometry.bounds().getZSpan())));
        Pattern pattern = Patterns.find(picked.pattern()).orElse(null);
        if (pattern != null) {
            Chosen knobs = Chosen.load(pattern.knobs(), picked.knobs());
            for (Schema.Setting setting : pattern.knobs().settings()) {
                knobRow(picked, setting, knobs).ifPresent(card::addChildren);
            }
        }
        Button turn = new Button().setText(Component.translatable(TOKEN + ".turn"));
        Tokens.name(turn, TOKEN + ".turn");
        List<ShipAssemblies.Snap> ways = ShipEdits.turns(assemblies, assembly, picked.id());
        boolean alone = assembly.rooms().size() == 1;
        turn.setActive(alone || ways.size() > 1);
        turn.setOnClick(event -> turn(picked, ways));
        Button remove = new Button().setText(Component.translatable(TOKEN + ".remove"));
        Tokens.name(remove, TOKEN + ".remove");
        remove.setOnClick(event -> {
            room = Optional.empty();
            change(ShipEdits.remove(assemblies, assembly, picked.id()));
        });
        card.addChildren(Rows.actions(turn, remove));
    }

    private Optional<UIElement> knobRow(ShipAssembly.Room picked, Schema.Setting setting, Chosen knobs) {
        UIElement row = Rows.row();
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
        return Optional.of(row);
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
            }), opened -> picker = opened);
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
        ShipAssembly.Join held = assembly.joins().stream().filter(join -> join.first().room().equals(picked.id())
            || join.second().room().equals(picked.id())).findFirst().orElseThrow();
        int at = 0;
        for (int index = 0; index < ways.size(); index++) {
            var way = ways.get(index);
            if (way.room().rotation() == picked.rotation() && way.room().origin().equals(picked.origin())
                    && way.join().equals(held)) {
                at = index;
            }
        }
        change(ShipEdits.place(assemblies, assembly, ways.get((at + 1) % ways.size())));
    }

    // ------------------------------------------------------------------------------------------------- checks

    private void fillChecks() {
        checks.clearAllChildren();
        if (assembly.rooms().isEmpty()) {
            checks.addChildren(Rows.note(Component.translatable(TOKEN + ".check.empty")));
            return;
        }
        for (var hint : check.hints()) {
            var port = drawn.get(hint.end().room()).ports().get(hint.end().port());
            checks.addChildren(line(Component.translatable(TOKEN + ".check." + hint.reason(),
                ShipLook.title(find(hint.end().room()).pattern()), ShipLook.type(port.type())),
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
                net.map(each -> ShipLook.type(each.type())).orElse(Component.empty())), ShipLook.CLASH, () -> { }));
        }
        if (check.hints().isEmpty() && check.routing().isEmpty() && check.problems().isEmpty()) {
            checks.addChildren(line(Component.translatable(TOKEN + ".check.ready"), ShipLook.GOOD, () -> { }));
        }
        checks.addChildren(Rows.note(Component.translatable(TOKEN + ".check.free", check.free().size())));
        BoundingBox whole = BoundingBox.encapsulatingBoxes(drawn.values().stream()
            .map(ShipAssemblies.Geometry::bounds).toList()).orElse(null);
        if (whole != null) {
            checks.addChildren(Rows.note(Component.translatable(TOKEN + ".check.whole", whole.getXSpan(),
                whole.getYSpan(), whole.getZSpan(), assemblies.cells(drawn.values()).values().stream()
                    .filter(cell -> !cell.state().isAir()).count())));
            // Sable's own block masses; without Sable nothing is told rather than a guess.
            scene.balance().ifPresent(balance -> {
                net.minecraft.world.phys.Vec3 middle = new net.minecraft.world.phys.Vec3(
                    (whole.minX() + whole.maxX() + 1) / 2.0, (whole.minY() + whole.maxY() + 1) / 2.0,
                    (whole.minZ() + whole.maxZ() + 1) / 2.0);
                checks.addChildren(Rows.note(Component.translatable(TOKEN + ".check.mass",
                    String.format(java.util.Locale.ROOT, "%.0f", balance.mass()))));
                checks.addChildren(Rows.note(Component.translatable(TOKEN + ".check.balance",
                    String.format(java.util.Locale.ROOT, "%.1f", balance.centre().distanceTo(middle)))));
            });
        }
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
        refresh();
    }

    // ----------------------------------------------------------------------------------------------- the scene

    private void clicked(BlockPos at) {
        Optional<ShipScene.Mark> mark = scene.mark(at);
        if (mark.isPresent()) {
            port = port.equals(Optional.of(mark.get().end())) ? Optional.empty() : Optional.of(mark.get().end());
            room = Optional.empty();
        } else {
            port = Optional.empty();
            room = drawn.values().stream().filter(geometry -> geometry.cells().containsKey(at)
                    && !geometry.cells().get(at).state().isAir())
                .map(geometry -> geometry.room().id()).findFirst()
                .or(() -> drawn.values().stream().filter(geometry -> geometry.bounds().isInside(at))
                    .map(geometry -> geometry.room().id()).findFirst());
        }
        status = Component.empty();
        refused = List.of();
        refresh();
    }

    private Optional<ShipScene.Mark> shown = Optional.empty();

    // The port under the pointer says what it is.
    private void hover() {
        Optional<ShipScene.Mark> now = scene.hovered();
        if (now.equals(shown)) {
            return;
        }
        shown = now;
        scene.style(style -> style.tooltips(now.<Component>map(mark -> Component.translatable(TOKEN + ".port",
            ShipLook.title(find(mark.end().room()).pattern()), ShipLook.type(mark.port().type())))
            .orElse(Component.empty())));
    }

    // ----------------------------------------------------------------------------------------------- saving

    private void save() {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        Optional<UUID> colony = Books.heldColony(player);
        if (colony.isEmpty()) {
            status = Component.translatable(TOKEN + ".no_book");
            refresh();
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

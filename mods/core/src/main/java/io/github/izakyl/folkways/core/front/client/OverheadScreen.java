package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.front.api.ui.Inks;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.api.ui.Cue;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.api.ui.Placing;
import io.github.izakyl.folkways.core.front.engine.item.HeldBook;
import io.github.izakyl.folkways.core.world.api.Fields;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Frees the mouse over the view from above, and hands what it does in the world to the book. Its controls keep to the
 * edges, each to its own: the mode switch at the top right; in the build mode the book's tools along the top, a row of
 * groups with the open group's tools revealed under it, the colony's markings to show down the right, and what is
 * being drawn, with what to do with it, along the bottom. A key that presses a button is worn in that button's
 * corner; the key hints down the left keep to what has no button. Another mode lays out only
 * its own tools; the bottom and the right are then the tool's, for its cards and docks.
 */
final class OverheadScreen extends Screen {
    private static final int MARGIN = 6;
    private static final int GAP = 2;
    /** Between the tools that pick what to draw and the shelves beside them. */
    private static final int GROUP_GAP = 6;
    /** The dock needs its minimum window height and room around it. */
    private static final int LAYER_DOCK_ROOM = CardDock.MIN_HEIGHT + 4 * MARGIN;
    private static final int STATUS_HEIGHT = 12;
    private static final int STATUS = Inks.TEXT;
    private static final int BED = Inks.PLATE;
    /** How far down the game's toasts (a tutorial's, an advancement's) reach from the top right. */
    private static final int TOASTS = 32;
    /** How wide the game's toasts are, at the top right. */
    private static final int TOASTS_WIDE = 160;
    /** The thin line joining an open group to the tools it reveals. */
    private static final int STEM = 0x806BA88A;
    /** The View panel: its bed, its padding, its title's and sections' words, and the room above a section. */
    private static final int PANEL_BED = Inks.PLATE;
    private static final int PANEL_PADDING = 3;
    private static final int PANEL_TITLE = Inks.TEXT;
    private static final int PANEL_SECTION = Inks.HEADING;
    private static final int SECTION_GAP = 4;
    /** How tall a chip of the View panel is, and how far its General's own switches sit in from the edge. */
    private static final int PANEL_CHIP = 14;
    private static final int SWITCH_INDENT = 2 * GAP;
    /** The longest the zoom bar grows on a tall window. */
    private static final int ZOOM_BAR_TALLEST = 160;

    /** What the top holds over the key hints, and how much the bottom holds under them. */
    private static ScreenRectangle tools = ScreenRectangle.empty();
    private static int bottomBand;
    /** Where the dock down the right begins: under the mode switch, and the layers when they are shown. */
    private static int dockTop = TOASTS + 2 * GAP + Chip.HEIGHT + 4 * GAP;
    /** The mode switch, with the toasts' corner over it, and the View panel under it when it is shown. */
    private static ScreenRectangle switched = ScreenRectangle.empty();
    private static ScreenRectangle modeSwitch = ScreenRectangle.empty();
    private static ScreenRectangle panel = ScreenRectangle.empty();

    /** The top of the dock down the right, clear of the mode switch and the layers. */
    static int dockTop() {
        return dockTop;
    }

    /** The top of the key hints, as wide as they are drawn: clear of the tools when they reach over them. */
    static int hintsTop(int hintsRight) {
        return tools.width() > 0 && hintsRight + GAP >= tools.left() ? tools.bottom() + 2 * GAP : MARGIN;
    }

    /** The bottom of the key hints, clear of what is being drawn and its buttons. */
    static int hintsBottom(int height) {
        return height - bottomBand - MARGIN;
    }

    /** What stands at the right that the key hints keep left of: the mode switch, the View panel and the dock. */
    static List<ScreenRectangle> aside() {
        List<ScreenRectangle> areas = new ArrayList<>(List.of(modeSwitch, panel));
        areas.addAll(CardDock.DOCK.covered());
        return areas.stream().filter(area -> area.width() > 0).toList();
    }

    /**
     * How high a card standing in the world between {@code left} and {@code right} may reach: under whatever of the
     * view's own controls along the top it would meet, the toasts' corner included.
     */
    static int ceiling(int left, int right) {
        int ceiling = GAP;
        for (ScreenRectangle area : List.of(tools, switched, panel)) {
            if (area.width() > 0 && area.left() < right && area.right() > left) {
                ceiling = Math.max(ceiling, area.bottom() + 2 * GAP);
            }
        }
        return ceiling;
    }

    private long lastFrameMs = Util.getMillis();
    private Laid laid;
    private boolean panelGeneral;
    private int statusTop;
    /** The groups and the open group's tools, where the wheel walks the group. */
    private ScreenRectangle wheeled = ScreenRectangle.empty();
    private Chip openChip;
    private Chip toolChip;
    private ScreenRectangle optioned = ScreenRectangle.empty();
    private ScreenRectangle revealed = ScreenRectangle.empty();
    /** Kept as the rest is laid out again, so a drag of it and its glow live through that. */
    private final ZoomBar zoomBar = new ZoomBar();

    private enum Drag {
        NONE,
        BLOCKED,
        PAN,
        ORBIT
    }

    private Drag middleDrag = Drag.NONE;
    private final Map<Integer, OverheadTools.Handler> toolDrags = new HashMap<>();
    private final Set<Integer> cancelledButtons = new HashSet<>();
    private final Set<Integer> toolKeys = new HashSet<>();
    private long toolRevision = OverheadTools.selectionRevision();
    private static final int SEARCH_WIDTH = 84;
    /** What the search over the tools holds, and whether it is being typed in. */
    private static String query = "";
    private static boolean searching;
    private EditBox search;
    /** What Enter in the search picks: the first tool it found. */
    private Runnable firstFound;

    /** Whether keys go to a field from above, the tools' search or one in the dock, rather than the camera. */
    static boolean typing() {
        return Minecraft.getInstance().screen instanceof OverheadScreen screen
            && screen.search != null && screen.search.isFocused() || CardDock.DOCK.typing();
    }

    /** The shape whose inspector was last opened. */
    private static Object inspected;

    private Optional<OverheadTools.Handler> handler() {
        if (toolRevision != OverheadTools.selectionRevision()) {
            cancelToolDrags();
            toolRevision = OverheadTools.selectionRevision();
        }
        if (minecraft.screen != this || HeldPlacement.holding()) {
            cancelToolDrags();
            return Optional.empty();
        }
        return OverheadTools.selectedHandler();
    }

    private void cancelToolDrags() {
        toolDrags.values().stream().distinct().forEach(OverheadTools.Handler::cancelPointer);
        cancelledButtons.addAll(toolDrags.keySet());
        toolDrags.clear();
    }

    /** What the buttons were laid out for; they are laid out again when it changes. */
    private record Laid(
        String picked, ResourceLocation open, Shape.Gesture gesture, boolean drafting, boolean ready,
        boolean placing, ResourceLocation tool, ResourceLocation mode, List<String> offered, List<String> acts,
        List<String> options, boolean inspecting, String query) {

        static Laid now() {
            List<String> offered = BookTools.entries().stream()
                .map(entry -> entry.key() + (entry.unavailable().isPresent() ? "!" : ""))
                .toList();
            Optional<OverheadTools.Tool> tool = OverheadTools.selected();
            // A tool of the build mode keeps its own group open, whatever the book was last set to.
            ResourceLocation open = tool.filter(picked -> picked.mode().equals(OverheadTools.BUILD))
                .map(OverheadTools.Tool::category).orElse(BookTools.openCategory().id());
            List<String> acts = OverheadTools.selectedHandler().map(OverheadTools.Handler::actions)
                .orElse(List.of()).stream().map(act -> act.nameKey() + act.keys()).toList();
            // The settings are laid out again when their names change; what is on is read as they are drawn.
            List<String> options = OverheadTools.selectedHandler().map(OverheadTools.Handler::options)
                .orElse(List.of()).stream().map(row -> row.stream()
                    .map(option -> (option.apart() ? "|" : "") + option.name().getString()
                        + option.tip().map(Component::getString).orElse(""))
                    .collect(java.util.stream.Collectors.joining("\n"))).toList();
            return new Laid(BookTools.picked().map(BookTools.Entry::key).orElse(""), open,
                BookTools.gesture(), BookTools.drafting(), BookTools.ready(), HeldPlacement.holding(),
                tool.map(OverheadTools.Tool::id).orElse(null), OverheadTools.mode(), offered, acts, options,
                CardDock.DOCK.inspecting(), OverheadScreen.query);
        }

        boolean building() {
            return mode.equals(OverheadTools.BUILD);
        }

        /** Whether a tool of the build mode, rather than the book, takes the clicks. */
        boolean tooled() {
            return tool != null && building();
        }
    }

    OverheadScreen() {
        super(Component.empty());
    }

    @Override
    protected void init() {
        Lens.sync();
        laid = Laid.now();
        tools = ScreenRectangle.empty();
        wheeled = ScreenRectangle.empty();
        revealed = ScreenRectangle.empty();
        openChip = null;
        toolChip = null;
        optioned = ScreenRectangle.empty();
        bottomBand = 0;
        dockTop = TOASTS + 2 * GAP + Chip.HEIGHT + 4 * GAP;
        switched = ScreenRectangle.empty();
        modeSwitch = ScreenRectangle.empty();
        panel = ScreenRectangle.empty();
        addRenderableWidget(zoomBar);
        if (HeldBook.bound(minecraft.player).isEmpty()) {
            return;
        }
        boolean busy = laid.placing() || laid.drafting();
        List<Chip> modes = modes(busy);
        int modesWidth = widthOf(modes, 0);
        int modeLeft = width - MARGIN - modesWidth;
        int modesTop = TOASTS + 2 * GAP;
        if (laid.building()) {
            modesTop = building(busy, modeLeft);
        } else {
            moded(busy, modeLeft);
        }
        row(modes, modeLeft, modesTop, 0);
        int corner = Math.min(modeLeft, width - TOASTS_WIDE);
        switched = new ScreenRectangle(corner, 0, width - corner, modesTop + Chip.HEIGHT);
        modeSwitch = new ScreenRectangle(modeLeft, modesTop, modesWidth, Chip.HEIGHT);
        dockTop = modesTop + Chip.HEIGHT + 4 * GAP;
        if (laid.building()) {
            layers(dockTop);
        }
        CardDock.DOCK.attach(this, this::addRenderableWidget);
    }

    /**
     * Nothing takes the keyboard when the view opens, even after a key: the search, the first of its children, would
     * otherwise keep Escape and Tab from the view.
     */
    @Override
    protected void setInitialFocus() {
    }

    /** The mode switch at the top right, under where the game's toasts show; laid out by the caller. */
    private List<Chip> modes(boolean busy) {
        List<Chip> chips = new ArrayList<>();
        List<OverheadTools.Mode> available = availableModes();
        ResourceLocation tabbed = nextMode(available, laid.mode(), 1);
        for (OverheadTools.Mode mode : available) {
            boolean building = mode.id().equals(OverheadTools.BUILD);
            Component name = Component.translatable(mode.nameKey());
            Chip chip = new Chip(name, new ItemStack(BuiltInRegistries.ITEM.get(mode.icon())),
                () -> laid.mode().equals(mode.id()), () -> switchTo(mode.id()));
            if (!building && !laid.mode().equals(mode.id())) {
                waitsForDraft(chip, name, busy);
            }
            if (mode.id().equals(tabbed) && !mode.id().equals(laid.mode())) {
                chip.keys(Cue.Key.TAB);
            }
            chips.add(chip);
        }
        return chips;
    }

    private static List<OverheadTools.Mode> availableModes() {
        return OverheadTools.modes().stream()
            .filter(mode -> mode.id().equals(OverheadTools.BUILD) || !OverheadTools.tools(mode.id()).isEmpty())
            .toList();
    }

    private static ResourceLocation nextMode(List<OverheadTools.Mode> modes, ResourceLocation current, int step) {
        int at = modes.stream().map(OverheadTools.Mode::id).toList().indexOf(current);
        return modes.get(Math.floorMod(at + step, modes.size())).id();
    }

    private static void switchTo(ResourceLocation mode) {
        if (mode.equals(OverheadTools.mode())) {
            return;
        }
        if (mode.equals(OverheadTools.BUILD)) {
            OverheadTools.deselect();
            return;
        }
        OverheadTools.tools(mode).stream().findFirst().ifPresent(tool -> {
            BookTools.drop();
            HeldPlacement.clear();
            OverheadTools.select(tool.id());
        });
    }

    /**
     * The build mode: the groups of the book's tools along the top with the open group's tools under it, the layers
     * down the right, and what is being drawn along the bottom.
     */
    private int building(boolean busy, int modeLeft) {
        // A search over every group's tools at the left of the band; what it finds hangs under the groups.
        search = new EditBox(font, MARGIN, MARGIN, SEARCH_WIDTH, Chip.HEIGHT,
            Component.translatable("folkways.overhead.search"));
        search.setHint(Component.translatable("folkways.overhead.search").withStyle(ChatFormatting.GRAY));
        search.setValue(query);
        search.setResponder(typed -> query = typed);
        addRenderableWidget(search);
        if (searching) {
            setFocused(search);
            search.setFocused(true);
        }
        int bandLeft = MARGIN + SEARCH_WIDTH + GROUP_GAP;

        Map<Category, List<BookTools.Entry>> grouped = new java.util.TreeMap<>(Category.ORDER);
        grouped.putAll(BookTools.grouped());
        // The build mode's own tools stand in their groups beside the book's.
        List<OverheadTools.Tool> own = OverheadTools.tools(OverheadTools.BUILD);
        own.forEach(tool -> grouped.computeIfAbsent(Category.of(tool.category()), ignored -> new ArrayList<>()));
        ResourceLocation open = laid.open();
        List<Chip> groups = new ArrayList<>();
        for (Map.Entry<Category, List<BookTools.Entry>> group : grouped.entrySet()) {
            Category category = group.getKey();
            boolean lit = category.id().equals(open);
            Component name = Component.translatable(category.nameKey());
            Optional<OverheadTools.Tool> first = own.stream()
                .filter(tool -> tool.category().equals(category.id())).findFirst();
            Chip chip = Chip.tool(name, new ItemStack(BuiltInRegistries.ITEM.get(category.icon())),
                () -> laid.open().equals(category.id()), () -> {
                    if (!BookTools.open(category) && !busy) {
                        first.ifPresent(OverheadScreen::pick);
                    }
                }, lit);
            boolean bookGroup = group.getValue().stream().anyMatch(entry -> entry.unavailable().isEmpty());
            if (!bookGroup && first.isPresent()) {
                waitsForDraft(chip, name, busy);
            } else {
                chip.active = bookGroup;
                chip.setTooltip(Tooltip.create(chip.active ? name : unavailable(name, group.getValue())));
            }
            groups.add(chip);
            if (lit) {
                openChip = chip;
            }
        }

        List<Chip> picks = new ArrayList<>();
        Category openCategory = Category.of(open);
        String sought = laid.query().strip().toLowerCase(java.util.Locale.ROOT);
        boolean finding = !sought.isEmpty();
        firstFound = null;
        List<BookTools.Entry> listed = finding ? grouped.values().stream().flatMap(List::stream)
            .filter(entry -> found(entry.name(), sought)).toList() : grouped.getOrDefault(openCategory, List.of());
        for (BookTools.Entry entry : listed) {
            if (finding && firstFound == null && entry.unavailable().isEmpty()) {
                firstFound = () -> BookTools.choose(entry.key());
            }
            boolean picked = !laid.tooled() && laid.picked().equals(entry.key());
            Chip chip = Chip.tool(entry.name(), entry.icon(),
                () -> !laid.tooled() && laid.picked().equals(entry.key()),
                () -> BookTools.choose(entry.key()), picked);
            chip.active = entry.unavailable().isEmpty();
            chip.setTooltip(Tooltip.create(told(entry.name(), entry.how(), entry.unavailable())));
            // The wheel over the tools walks the group from the one picked.
            if (picked) {
                chip.keys(Cue.Key.WHEEL);
            }
            picks.add(chip);
        }
        for (OverheadTools.Tool tool : own) {
            Component name = Component.translatable(tool.nameKey());
            if (finding ? !found(name, sought) : !Category.of(tool.category()).equals(openCategory)) {
                continue;
            }
            if (finding && firstFound == null && !busy) {
                firstFound = () -> pick(tool);
            }
            boolean picked = tool.id().equals(laid.tool());
            Chip chip = Chip.tool(name, new ItemStack(BuiltInRegistries.ITEM.get(tool.icon())),
                () -> tool.id().equals(laid.tool()), () -> pick(tool), picked);
            waitsForDraft(chip, name, busy);
            picks.add(chip);
            if (picked) {
                toolChip = chip;
            }
        }
        List<Chip> shelves = new ArrayList<>();
        for (Placing.Shelf shelf : Placing.shelves()) {
            Component name = Component.translatable(shelf.nameKey());
            if (finding ? !found(name, sought) : !Category.of(shelf.category()).equals(openCategory)) {
                continue;
            }
            Chip chip = Chip.tool(name, new ItemStack(BuiltInRegistries.ITEM.get(shelf.icon())), () -> false,
                shelf.open(), false);
            waitsForDraft(chip, name, busy);
            shelves.add(chip);
        }
        // A group that is one tool of the mode's own, and nothing else, is that tool: its button stands for it and
        // the tool's settings hang straight under the group.
        if (!finding && listed.isEmpty() && shelves.isEmpty() && picks.size() == 1 && openChip != null
            && picks.getFirst() == toolChip) {
            picks.clear();
            toolChip = openChip;
        }
        int revealedTop = MARGIN + Chip.HEIGHT + 2 * GAP + 1;
        int picksWidth = widthOf(picks, GAP) + (shelves.isEmpty() ? 0
            : (picks.isEmpty() ? 0 : GROUP_GAP) + widthOf(shelves, GAP));
        int groupsWidth = widthOf(groups, GAP);
        // Where the band beside the mode switch is too narrow for the groups or their tools, as in a small window,
        // the band takes the whole width and the mode switch steps down under it.
        boolean stacked = bandLeft + Math.max(groupsWidth, picksWidth) > modeLeft - 4 * GAP;
        int bandRight = stacked ? width - MARGIN : modeLeft - 4 * GAP;
        int groupsLeft = centred(groupsWidth, bandLeft, bandRight);
        row(groups, groupsLeft, MARGIN, GAP);
        // The open group's tools hang under it, as far as the band lets them.
        int under = openChip == null ? groupsLeft + groupsWidth / 2 : openChip.getX() + openChip.getWidth() / 2;
        int picksLeft = Math.max(bandLeft, Math.min(under - picksWidth / 2, bandRight - picksWidth));
        int at = row(picks, picksLeft, revealedTop, GAP);
        if (!shelves.isEmpty()) {
            row(shelves, picks.isEmpty() ? picksLeft : at - GAP + GROUP_GAP, revealedTop, GAP);
        }
        // The search at the far left belongs to the band, so the key hints keep under it.
        int left = MARGIN;
        int right = Math.max(groupsLeft + groupsWidth, picksLeft + picksWidth);
        int bottom = picksWidth > 0 ? revealedTop + Chip.HEIGHT : MARGIN + Chip.HEIGHT;
        wheeled = new ScreenRectangle(left, MARGIN, right - left, bottom - MARGIN);
        revealed = picksWidth > 0 ? new ScreenRectangle(picksLeft, revealedTop, picksWidth, Chip.HEIGHT)
            : ScreenRectangle.empty();
        // The tool picked hangs its own settings under it, a row or more, as the group hangs its tools.
        if (laid.tooled() && toolChip != null) {
            optioned = options(toolChip, bottom + 2 * GAP + 1, bandLeft, bandRight);
            if (optioned.width() > 0) {
                left = Math.min(left, optioned.left());
                right = Math.max(right, optioned.right());
                bottom = optioned.bottom();
            }
        }
        tools = new ScreenRectangle(left, MARGIN, right - left, bottom - MARGIN);

        List<Chip> drafted = new ArrayList<>();
        // A shape held to be set down takes the clicks, so its own buttons stand in for the book's.
        if (laid.tooled()) {
            // A tool of the build mode puts its own buttons here instead.
            for (OverheadTools.Action action : OverheadTools.selectedHandler().map(OverheadTools.Handler::actions)
                    .orElse(List.of())) {
                drafted.add(act(action.nameKey(), action.pressed()).keys(action.keys().toArray(Cue.Key[]::new)));
            }
        } else if (laid.placing()) {
            drafted.add(act("folkways.keys.place.turn", () -> HeldPlacement.turn(1))
                .keys(Cue.Key.ALTERNATE, Cue.Key.WHEEL));
            drafted.add(act("folkways.keys.place.flip", () -> HeldPlacement.flip(1))
                .keys(Cue.Key.MODIFIER, Cue.Key.ALTERNATE, Cue.Key.WHEEL));
            drafted.add(act("folkways.keys.discard", HeldPlacement::discard).keys(Cue.Key.ESCAPE));
        } else if (!laid.inspecting()) {
            // An inspector open beside the shape says how big it is and hands it over: the bar gives way to it.
            if (laid.ready()) {
                boolean picked = !laid.picked().isEmpty() && !laid.picked().equals(BookTools.POINT);
                drafted.add(act(picked ? "folkways.keys.setup" : "folkways.keys.choose", BookTools::hand)
                    .keys(Cue.Key.ENTER));
            }
            if (laid.drafting()) {
                drafted.add(act("folkways.keys.undo", BookTools::undo).keys(Cue.Key.BACKSPACE));
                drafted.add(act("folkways.keys.discard", BookTools::drop).keys(Cue.Key.ESCAPE));
            }
        }
        statusTop = height - MARGIN - STATUS_HEIGHT;
        row(drafted, (width - widthOf(drafted, GAP)) / 2, statusTop - GAP - Chip.HEIGHT, GAP);
        bottomBand = drafted.isEmpty() ? STATUS_HEIGHT + GAP : STATUS_HEIGHT + Chip.HEIGHT + 3 * GAP;
        return stacked ? Math.max(TOASTS + 2 * GAP, tools.bottom() + 2 * GAP) : TOASTS + 2 * GAP;
    }

    /**
     * The selected tool's settings, in the rows it gives, centred under its button within the band; a row wider than
     * the band carries on in the next. Gives what they cover.
     */
    private ScreenRectangle options(Chip under, int top, int bandLeft, int bandRight) {
        List<List<OverheadTools.Option>> rows = OverheadTools.selectedHandler().map(OverheadTools.Handler::options)
            .orElse(List.of());
        List<List<Chip>> lines = new ArrayList<>();
        List<List<Integer>> gaps = new ArrayList<>();
        int room = bandRight - bandLeft;
        for (List<OverheadTools.Option> row : rows) {
            List<Chip> line = new ArrayList<>();
            List<Integer> before = new ArrayList<>();
            int wide = 0;
            for (OverheadTools.Option option : row) {
                Chip chip = new Chip(option.name(), option.icon(), option.lit(), option.pressed());
                option.tip().ifPresent(tip -> chip.setTooltip(Tooltip.create(tip)));
                int gap = line.isEmpty() ? 0 : option.apart() ? GROUP_GAP : GAP;
                if (!line.isEmpty() && wide + gap + chip.getWidth() > room) {
                    lines.add(line);
                    gaps.add(before);
                    line = new ArrayList<>();
                    before = new ArrayList<>();
                    wide = 0;
                    gap = 0;
                }
                line.add(chip);
                before.add(gap);
                wide += gap + chip.getWidth();
            }
            if (!line.isEmpty()) {
                lines.add(line);
                gaps.add(before);
            }
        }
        if (lines.isEmpty()) {
            return ScreenRectangle.empty();
        }
        int centre = under.getX() + under.getWidth() / 2;
        int left = Integer.MAX_VALUE;
        int right = Integer.MIN_VALUE;
        int at = top;
        for (int index = 0; index < lines.size(); index++) {
            List<Chip> line = lines.get(index);
            List<Integer> before = gaps.get(index);
            int wide = 0;
            for (int each = 0; each < line.size(); each++) {
                wide += before.get(each) + line.get(each).getWidth();
            }
            int x = Math.max(bandLeft, Math.min(centre - wide / 2, bandRight - wide));
            left = Math.min(left, x);
            right = Math.max(right, x + wide);
            for (int each = 0; each < line.size(); each++) {
                x += before.get(each);
                line.get(each).setPosition(x, at);
                addRenderableWidget(line.get(each));
                x += line.get(each).getWidth();
            }
            at += Chip.HEIGHT + GAP;
        }
        return new ScreenRectangle(left, top, right - left, at - GAP - top);
    }

    private static boolean found(Component name, String sought) {
        return name.getString().toLowerCase(java.util.Locale.ROOT).contains(sought);
    }

    /** Leaves the book's drawing for a tool of the build mode. */
    private static void pick(OverheadTools.Tool tool) {
        BookTools.unpick();
        BookTools.drop();
        HeldPlacement.clear();
        OverheadTools.select(tool.id());
    }

    /**
     * The View panel below the mode switch, from {@code top}: its title, then each section, Overlays (General and its
     * own switches first) and Heatmap, under a label of its own, on one bed. A short window lays the chips two to a
     * row, lower, and leaves the title out.
     */
    private void layers(int top) {
        panelGeneral = Lens.general();
        List<Chip> overlays = new ArrayList<>();
        overlays.add(lensChip(OverheadTools.GENERAL, "folkways.overhead.lens.general",
            "folkways.overhead.lens.general.tip"));
        OverheadTools.lenses().forEach(lens -> overlays.add(lensChip(lens.id(), lens.nameKey(), lens.tipKey())));
        List<Chip> heatmaps = Fields.all().stream().map(kind -> {
            String key = "folkways.overhead.lens.field." + kind.name();
            return lensChip(Lens.fieldId(kind), key, key + ".tip");
        }).toList();
        List<Chip> switches = new ArrayList<>();
        if (panelGeneral) {
            for (Layer layer : Layer.values()) {
                switches.add(new Chip(Component.translatable(layer.nameKey()), ItemStack.EMPTY,
                    layer::shown, layer::toggle).slim());
            }
        }
        int line = font.lineHeight + 1;
        int singleRows = overlays.size() + heatmaps.size() + (switches.size() + 1) / 2;
        int tall = 2 * PANEL_PADDING + line + 2 * (SECTION_GAP + line) + singleRows * (PANEL_CHIP + GAP);
        boolean compact = height - top - tall < LAYER_DOCK_ROOM;
        int radios = compact ? 2 : 1;
        int switchColumns = compact ? 4 : 2;
        // As wide as its widest row and no wider: each section's grid at its chips' own widths, and the words.
        int panelWidth = switches.isEmpty() ? 0 : SWITCH_INDENT + gridWidth(switches, switchColumns);
        if (panelGeneral) {
            panelWidth = Math.max(panelWidth, gridWidth(overlays.subList(0, 1), 1));
            panelWidth = Math.max(panelWidth, gridWidth(overlays.subList(1, overlays.size()), radios));
        } else {
            panelWidth = Math.max(panelWidth, gridWidth(overlays, radios));
        }
        panelWidth = Math.max(panelWidth, gridWidth(heatmaps, radios));
        int sectionGap = SECTION_GAP;
        if (compact) {
            sectionGap = GAP;
            line = font.lineHeight;
            top -= 2 * GAP;
        }
        int labelled = java.util.stream.Stream.of("folkways.overhead.view", "folkways.overhead.lens.overlays",
            "folkways.overhead.lens.heatmap").mapToInt(key -> font.width(Component.translatable(key))).max().orElse(0);
        panelWidth = Math.max(panelWidth, labelled);
        int right = width - MARGIN;
        int left = right - panelWidth;
        // One bed under the whole panel keeps its words legible on snow and on night alike; it is laid before the
        // chips, which need only a tint when selected or hovered.
        addRenderableOnly((graphics, mouseX, mouseY, partialTick) -> {
            if (panel.width() > 0) {
                graphics.fill(panel.left(), panel.top(), panel.right(), panel.bottom(), PANEL_BED);
            }
        });
        int at = top + PANEL_PADDING;
        if (!compact) {
            label("folkways.overhead.view", left, at, PANEL_TITLE);
            at += line;
            int rule = at;
            addRenderableOnly((graphics, mouseX, mouseY, partialTick) ->
                graphics.fill(left, rule, right, rule + 1, STEM));
            at += 1;
        }
        at += compact ? 0 : sectionGap;
        label("folkways.overhead.lens.overlays", left, at, PANEL_SECTION);
        at += line;
        if (panelGeneral) {
            at = lensRows(overlays.subList(0, 1), left, at, panelWidth, 1, compact);
            at = lensRows(switches, left + SWITCH_INDENT, at, panelWidth - SWITCH_INDENT, switchColumns, compact);
            at = lensRows(overlays.subList(1, overlays.size()), left, at, panelWidth, radios, compact);
        } else {
            at = lensRows(overlays, left, at, panelWidth, radios, compact);
        }
        at += sectionGap - (compact ? 1 : GAP);
        label("folkways.overhead.lens.heatmap", left, at, PANEL_SECTION);
        at += line;
        at = lensRows(heatmaps, left, at, panelWidth, radios, compact);
        int bottom = at - (compact ? 1 : GAP) + PANEL_PADDING;
        panel = new ScreenRectangle(left - PANEL_PADDING, top, panelWidth + 2 * PANEL_PADDING, bottom - top);
        dockTop = bottom + 2 * GAP;
    }

    private Chip lensChip(ResourceLocation id, String name, String tip) {
        Chip chip = new Chip(Component.translatable(name), ItemStack.EMPTY, () -> Lens.shows(id),
            () -> Lens.choose(id)).slim();
        chip.setTooltip(Tooltip.create(Component.translatable(tip)));
        return chip;
    }

    private void label(String key, int left, int top, int color) {
        addRenderableOnly((graphics, mouseX, mouseY, partialTick) ->
            graphics.drawString(font, Component.translatable(key), left, top, color, true));
    }

    /** The natural width of each column of {@code chips} laid {@code columns} to a row. */
    private static int[] columnWidths(List<Chip> chips, int columns) {
        int[] widths = new int[columns];
        for (int i = 0; i < chips.size(); i++) {
            int column = i % columns;
            // A last row of one chip spans the row, so it only needs the row's width, not its column's.
            if (column == 0 && i + 1 == chips.size() && columns > 1) {
                continue;
            }
            widths[column] = Math.max(widths[column], chips.get(i).getWidth());
        }
        return widths;
    }

    /** How wide {@code chips} lay {@code columns} to a row, each column as wide as its widest chip. */
    private static int gridWidth(List<Chip> chips, int columns) {
        int[] widths = columnWidths(chips, columns);
        int wide = (columns - 1) * GAP;
        for (int column : widths) {
            wide += column;
        }
        if (columns > 1 && chips.size() % columns == 1) {
            wide = Math.max(wide, chips.getLast().getWidth());
        }
        return wide;
    }

    /**
     * Lays {@code chips} {@code columns} to a row across {@code width}, the columns lined up and the room left over
     * shared between them; a last row of one chip spans the row.
     */
    private int lensRows(List<Chip> chips, int left, int top, int width, int columns, boolean compact) {
        int chipHeight = compact ? 12 : PANEL_CHIP;
        int rowGap = compact ? 1 : GAP;
        int[] widths = columnWidths(chips, columns);
        int spare = width - (columns - 1) * GAP;
        for (int column : widths) {
            spare -= column;
        }
        int[] starts = new int[columns];
        int[] sized = new int[columns];
        int x = 0;
        for (int column = 0; column < columns; column++) {
            int share = spare / columns + (column < spare % columns ? 1 : 0);
            starts[column] = x;
            sized[column] = widths[column] + share;
            x += sized[column] + GAP;
        }
        for (int i = 0; i < chips.size(); i += columns) {
            int count = Math.min(columns, chips.size() - i);
            for (int column = 0; column < count; column++) {
                Chip chip = chips.get(i + column);
                chip.setWidth(count == 1 ? width : sized[column]);
                chip.setHeight(chipHeight);
                chip.setPosition(left + starts[column], top);
                addRenderableWidget(chip);
            }
            top += chipHeight + rowGap;
        }
        return top;
    }

    /** Any mode but building: its own tools along the top when it has several, and nothing of the book's. */
    private void moded(boolean busy, int modeLeft) {
        List<Chip> chips = new ArrayList<>();
        List<OverheadTools.Tool> own = OverheadTools.tools(laid.mode());
        if (own.size() > 1) {
            for (OverheadTools.Tool tool : own) {
                Component name = Component.translatable(tool.nameKey());
                Chip chip = Chip.tool(name, new ItemStack(BuiltInRegistries.ITEM.get(tool.icon())),
                    () -> tool.id().equals(laid.tool()),
                    () -> {
                        BookTools.drop();
                        HeldPlacement.clear();
                        OverheadTools.select(tool.id());
                    },
                    tool.id().equals(laid.tool()));
                waitsForDraft(chip, name, busy);
                chips.add(chip);
            }
        }
        OverheadTools.selected().filter(tool -> !tool.actionKey().isEmpty())
            .ifPresent(tool -> chips.add(act(tool.actionKey(), tool.open())));
        if (chips.isEmpty()) {
            return;
        }
        int rowWidth = widthOf(chips, GAP);
        int left = centred(rowWidth, MARGIN, modeLeft - 4 * GAP);
        row(chips, left, MARGIN, GAP);
        tools = new ScreenRectangle(left, MARGIN, rowWidth, Chip.HEIGHT);
    }

    private static int centred(int rowWidth, int bandLeft, int bandRight) {
        int left = (bandLeft + bandRight - rowWidth) / 2;
        return Math.max(bandLeft, Math.min(left, bandRight - rowWidth));
    }

    // A group with nothing to pick cannot be opened, so its own tooltip says why each of its tools is unavailable.
    private static Component unavailable(Component name, List<BookTools.Entry> entries) {
        MutableComponent told = name.copy();
        entries.forEach(entry -> entry.unavailable().ifPresent(why -> told.append("\n").append(entry.name())
            .append(": ").append(why.copy().withStyle(ChatFormatting.RED))));
        return told;
    }

    private static Component told(Component name, Component how, Optional<Component> unavailable) {
        MutableComponent told = name.copy().append("\n").append(how.copy().withStyle(ChatFormatting.GRAY));
        unavailable.ifPresent(why -> told.append("\n").append(why.copy().withStyle(ChatFormatting.RED)));
        return told;
    }

    // What leaves the book's drawing for something else waits until the drawing is finished or let go.
    private static void waitsForDraft(Chip chip, Component name, boolean busy) {
        chip.active = !busy;
        chip.setTooltip(Tooltip.create(busy
            ? name.copy().append("\n").append(Component.translatable("folkways.overhead.tools.finish_draft")
                .withStyle(ChatFormatting.GRAY))
            : name));
    }

    private static Chip act(String nameKey, Runnable pressed) {
        return new Chip(Component.translatable(nameKey), ItemStack.EMPTY, () -> true, pressed);
    }

    /** Lays chips out in a line from the left; gives where the next would go. */
    private int row(List<Chip> chips, int left, int top, int gap) {
        int at = left;
        for (Chip chip : chips) {
            chip.setPosition(at, top);
            addRenderableWidget(chip);
            at += chip.getWidth() + gap;
        }
        return at;
    }

    private static int widthOf(List<Chip> chips, int gap) {
        int width = Math.max(0, chips.size() - 1) * gap;
        for (Chip chip : chips) {
            width += chip.getWidth();
        }
        return width;
    }

    @Override
    public void tick() {
        Lens.sync();
        if (!Laid.now().equals(laid) || panelGeneral != Lens.general() && laid.building()) {
            rebuildWidgets();
        }
        inspect();
    }

    /**
     * A shape drawn whole for what was picked opens its inspector beside it, once for each shape: one put away stays
     * away until the shape changes. A kind's inspector follows its shape as it is changed; an offer's opens again.
     */
    private void inspect() {
        Optional<?> shape = laid.building() && !laid.tooled() && BookTools.ready() && BookTools.picked().isPresent()
            ? BookTools.shape() : Optional.empty();
        if (shape.isEmpty()) {
            inspected = null;
            return;
        }
        if (shape.get().equals(inspected)) {
            return;
        }
        inspected = shape.get();
        boolean following = CardDock.DOCK.inspecting()
            && BookTools.picked().filter(BookTools.Kind.class::isInstance).isPresent();
        if (!following) {
            BookTools.hand();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        Overhead.fly(minecraft, (now - lastFrameMs) / 1000.0D);
        Overhead.drawBackdrop(graphics, partialTick);
        lastFrameMs = now;

        OverheadTools.renderOverlays(graphics, partialTick);
        handler().ifPresent(handler -> handler.render(graphics, mouseX, mouseY, partialTick));
        if (ColonyHighlightState.controlling()) {
            // The marks of what can be worked, and the leads from open menus to theirs, under every window.
            ControlMenus.leads(graphics);
            ControlMarks.render(graphics, mouseX, mouseY, !overButton(mouseX, mouseY) && !reserved(mouseX, mouseY));
        }
        KeyHints.renderOverhead(graphics);

        if (laid.building() && !laid.inspecting()) {
            status().ifPresent(status -> {
                int textWidth = font.width(status);
                int left = (width - textWidth) / 2;
                graphics.fill(left - 3, statusTop, left + textWidth + 3, statusTop + STATUS_HEIGHT, BED);
                graphics.drawString(font, status, left, statusTop + 2, STATUS, true);
            });
            // The open group's tools hang from it on a thin stem.
            if (openChip != null && revealed.width() > 0) {
                int stem = openChip.getX() + openChip.getWidth() / 2;
                int stemX = Math.max(revealed.left(), Math.min(stem, revealed.right() - 1));
                graphics.fill(stemX, openChip.getY() + Chip.HEIGHT, stemX + 1, revealed.top(), STEM);
            }
            // And the tool picked its settings, on one of its own.
            if (toolChip != null && optioned.width() > 0) {
                int stem = toolChip.getX() + toolChip.getWidth() / 2;
                int stemX = Math.max(optioned.left(), Math.min(stem, optioned.right() - 1));
                graphics.fill(stemX, toolChip.getY() + Chip.HEIGHT, stemX + 1, optioned.top(), STEM);
            }
        }
        ColonyDebugState.panel(graphics, minecraft);
        placeZoomBar();
        for (var renderable : renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }
        int bottomInset = handler().map(OverheadTools.Handler::bottomInset).orElse(0);
        if (!overButton(mouseX, mouseY) && mouseY < height - bottomInset && !reserved(mouseX, mouseY)
                && !(ColonyHighlightState.controlling() && ControlMarks.at(mouseX, mouseY).isPresent())) {
            HoverCard.render(graphics, minecraft, mouseX, mouseY);
        }
    }

    /**
     * The zoom bar down the right, about the middle of the height, under the View panel and over what the selected
     * tool holds along the bottom; left of the dock, or of what the tool holds at the right, when they would cover it.
     */
    private void placeZoomBar() {
        int bottom = height - MARGIN - Math.max(bottomBand, handler().map(OverheadTools.Handler::bottomInset).orElse(0));
        int top = dockTop;
        int tall = Math.min(ZOOM_BAR_TALLEST, (bottom - top) * 3 / 4);
        top = Math.max(top, Math.min(height / 2 - tall / 2, bottom - tall));
        int left = width - MARGIN - ZoomBar.WIDTH;
        List<ScreenRectangle> areas = new ArrayList<>(handler().map(OverheadTools.Handler::reserved)
            .orElse(List.of()));
        areas.addAll(CardDock.DOCK.covered());
        areas.addAll(ControlMenus.covered());
        for (int pass = 0; pass < 2; pass++) {
            for (ScreenRectangle area : areas) {
                if (area.left() < left + ZoomBar.WIDTH + GAP && area.right() > left - GAP
                    && area.top() < top + tall && area.bottom() > top) {
                    left = area.left() - 2 * GAP - ZoomBar.WIDTH;
                }
            }
        }
        zoomBar.place(left, top, tall);
    }

    /** Whether a point lies on what the selected tool's own controls cover. */
    private boolean reserved(double mouseX, double mouseY) {
        List<ScreenRectangle> areas = new ArrayList<>(handler().map(OverheadTools.Handler::reserved)
            .orElse(List.of()));
        areas.addAll(CardDock.DOCK.covered());
        areas.addAll(ControlMenus.covered());
        return areas.stream().anyMatch(area -> mouseX >= area.left() && mouseX < area.right()
            && mouseY >= area.top() && mouseY < area.bottom());
    }

    private Optional<Component> status() {
        if (laid.tooled()) {
            return handler().flatMap(OverheadTools.Handler::status);
        }
        return switch (laid.gesture()) {
            case BOX -> ZoneSelection.status();
            case LINE -> PathSelection.status();
            case POINT -> Optional.empty();
        };
    }

    private boolean overButton(double mouseX, double mouseY) {
        return children().stream().anyMatch(child -> child.isMouseOver(mouseX, mouseY));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        handler();
        cancelledButtons.remove(button);
        // A press anywhere but the search gives the keyboard back to the view.
        if (search != null && search.isFocused() && !search.isMouseOver(mouseX, mouseY)) {
            search.setFocused(false);
            setFocused(null);
            searching = false;
        }
        if (button == InputConstants.MOUSE_BUTTON_MIDDLE) {
            // Camera gestures replace a tool's unfinished pointer gesture, whichever button began
            // first.
            cancelToolDrags();
            // Ownership is decided at press, not by whichever modifier happens to be held on a
            // later frame.
            middleDrag = overButton(mouseX, mouseY) ? Drag.BLOCKED
                : hasAltDown() && !Overhead.aligning() ? Drag.ORBIT : Drag.PAN;
            if (middleDrag == Drag.PAN || middleDrag == Drag.ORBIT) {
                Overhead.beginOrbitDrag(minecraft, middleDrag == Drag.ORBIT);
                return true;
            }
        }
        if (button != InputConstants.MOUSE_BUTTON_MIDDLE && CardDock.DOCK.pressed(mouseX, mouseY, button)) {
            return true;
        }
        // A click on a mark opens or closes its menu, before the tool's own pick or box.
        if (button == InputConstants.MOUSE_BUTTON_LEFT && ColonyHighlightState.controlling()
                && !overButton(mouseX, mouseY) && ControlMarks.press(mouseX, mouseY)) {
            return true;
        }
        if (overButton(mouseX, mouseY)) {
            boolean taken = super.mouseClicked(mouseX, mouseY, button);
            // The search keeps the keyboard it was clicked for; anything else pressed gives it back.
            searching = search != null && getFocused() == search;
            if (searching) {
                return taken;
            }
            // A button pressed is not left holding the keyboard, where Enter and Space would press
            // it again.
            setFocused(null);
            return taken;
        }
        if (button != InputConstants.MOUSE_BUTTON_MIDDLE) {
            Optional<OverheadTools.Handler> handler = handler();
            if (middleDrag != Drag.NONE && handler.isPresent()) {
                cancelledButtons.add(button);
                return true;
            }
            if (handler.isPresent() && handler.get().mouseClicked(mouseX, mouseY, button)) {
                toolDrags.put(button, handler.get());
                return true;
            }
        }
        if (laid.building() && handler().isEmpty()) {
            // Nothing picked to draw: a click opens the card of what it lands on, docked, the camera kept still.
            // Ctrl picks up what is already there whatever is being drawn, but a point of the line drawn.
            boolean picking = BookTools.idle() || hasControlDown() && !HeldPlacement.holding()
                && !(BookTools.gesture() == Shape.Gesture.LINE && PathSelection.aimsPoint(minecraft.player));
            if (button == InputConstants.MOUSE_BUTTON_LEFT && picking) {
                return DockCards.pick(minecraft);
            }
            if (button == InputConstants.MOUSE_BUTTON_RIGHT && !HeldPlacement.holding()) {
                back();
                return true;
            }
        }
        return switch (button) {
            case InputConstants.MOUSE_BUTTON_LEFT -> FolkwaysClientGameEvents.click(minecraft);
            case InputConstants.MOUSE_BUTTON_RIGHT -> FolkwaysClientGameEvents.use(minecraft);
            default -> false;
        };
    }

    /**
     * A step back in the build mode, by the right button: the inspector put away with the shape kept, else the shape
     * let go, else what was picked to draw, back to picking from the world.
     */
    private void back() {
        if (CardDock.DOCK.inspecting()) {
            CardDock.DOCK.shown().ifPresent(io.github.izakyl.folkways.core.front.api.ui.Dock::close);
        } else if (BookTools.drafting()) {
            BookTools.drop();
        } else {
            BookTools.unpick();
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        handler();
        if (button == InputConstants.MOUSE_BUTTON_LEFT && zoomBar.dragging()) {
            zoomBar.drag(mouseY);
            return true;
        }
        if (cancelledButtons.contains(button)) {
            return true;
        }
        if (CardDock.DOCK.dragged(mouseX, mouseY, button, dragX, dragY)) {
            return true;
        }
        if (button != InputConstants.MOUSE_BUTTON_MIDDLE) {
            OverheadTools.Handler owner = toolDrags.get(button);
            if (owner != null && handler().filter(active -> active == owner).isPresent()) {
                owner.mouseDragged(mouseX, mouseY, button, dragX, dragY);
                return true;
            }
            return false;
        }
        switch (middleDrag) {
            case PAN -> Overhead.pan(minecraft, dragX, dragY);
            case ORBIT -> Overhead.orbit(dragX, dragY);
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        handler();
        if (button == InputConstants.MOUSE_BUTTON_LEFT && zoomBar.dragging()) {
            zoomBar.release();
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_MIDDLE) {
            middleDrag = Drag.NONE;
        }
        if (cancelledButtons.remove(button)) {
            return true;
        }
        if (CardDock.DOCK.released(mouseX, mouseY, button)) {
            return true;
        }
        OverheadTools.Handler owner = toolDrags.remove(button);
        if (owner != null) {
            if (handler().filter(active -> active == owner).isPresent()) {
                owner.mouseReleased(mouseX, mouseY, button);
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (ColonyDebugState.scroll(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (CardDock.DOCK.scrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        // The wheel over the book's tools walks the open group, as it walks along the hotbar.
        if (laid != null && laid.building() && wheeled.width() > 0 && mouseX >= wheeled.left()
            && mouseX < wheeled.right() && mouseY >= wheeled.top() && mouseY < wheeled.bottom()) {
            if (!laid.placing() && !laid.drafting() && scrollY != 0.0D) {
                BookTools.cycleWithin(scrollY < 0.0D ? 1 : -1);
            }
            return true;
        }
        if (handler().filter(tool -> tool.mouseScrolled(mouseX, mouseY, scrollY)).isPresent()) {
            return true;
        }
        if (!FolkwaysClientGameEvents.scroll(minecraft, scrollY)) {
            Overhead.dolly(scrollY, mouseX, mouseY);
        }
        return true;
    }

    /**
     * Sneak here only takes the camera down, so what it does with a click or the wheel in the player's own eyes
     * has keys of its own: Tab walks the modes (Shift+Tab goes back), and Backspace or Delete lets go of the
     * drawing.
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (toolKeys.contains(keyCode)) {
            return true;
        }
        if (search != null && search.isFocused()) {
            return searched(keyCode, scanCode, modifiers);
        }
        // A field of the dock being typed in keeps the keys it takes.
        if (CardDock.DOCK.keyed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (keyCode == InputConstants.KEY_TAB) {
            toolKeys.add(keyCode);
            tab(hasShiftDown() ? -1 : 1);
            return true;
        }
        // Tool shortcuts precede button focus: selecting a toolbar chip must not disable its
        // hotkeys.
        if (handler().filter(handler -> handler.keyPressed(keyCode, scanCode, modifiers)).isPresent()) {
            toolKeys.add(keyCode);
            return true;
        }
        switch (keyCode) {
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                if (!CardDock.DOCK.enter() && laid.building() && OverheadTools.selected().isEmpty()) {
                    BookTools.hand();
                }
                return true;
            }
            case InputConstants.KEY_ESCAPE -> {
                if (!escape()) {
                    onClose();
                }
                return true;
            }
            // Backspace takes back a step; letting the whole drawing go is Escape's.
            case InputConstants.KEY_BACKSPACE, InputConstants.KEY_DELETE -> {
                if (OverheadTools.selected().isPresent()) {
                    return super.keyPressed(keyCode, scanCode, modifiers);
                }
                if (HeldPlacement.holding()) {
                    HeldPlacement.discard();
                } else {
                    BookTools.undo();
                }
                return true;
            }
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
    }

    /**
     * Escape takes one step out at a time: the docked card or inspector put away (an inspector lets go of its shape),
     * then the shape held or being drawn, then what was picked to draw; false once there is nothing left but the view.
     */
    private boolean escape() {
        if (CardDock.DOCK.escape()) {
            return true;
        }
        if (ColonyHighlightState.controlling() && ControlMenus.escape()) {
            return true;
        }
        if (HeldPlacement.holding()) {
            HeldPlacement.discard();
            return true;
        }
        if (BookTools.drafting()) {
            BookTools.drop();
            return true;
        }
        if (OverheadTools.selected().filter(tool -> tool.mode().equals(OverheadTools.BUILD)).isPresent()) {
            OverheadTools.deselect();
            return true;
        }
        return laid.building() && BookTools.unpick();
    }

    /**
     * A key for the search being typed in: Enter picks the first tool it found, Escape lets the search go; either
     * gives the keyboard back. The rest are the field's.
     */
    private boolean searched(int keyCode, int scanCode, int modifiers) {
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER
            || keyCode == InputConstants.KEY_ESCAPE) {
            Runnable picked = keyCode == InputConstants.KEY_ESCAPE ? null : firstFound;
            query = "";
            searching = false;
            search.setFocused(false);
            setFocused(null);
            if (picked != null) {
                picked.run();
            }
            return true;
        }
        search.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    @Override
    public boolean charTyped(char typed, int modifiers) {
        if (CardDock.DOCK.typed(typed, modifiers)) {
            return true;
        }
        return super.charTyped(typed, modifiers);
    }

    private void tab(int step) {
        if (HeldBook.bound(minecraft.player).isEmpty() || BookTools.drafting() || HeldPlacement.holding()) {
            return;
        }
        switchTo(nextMode(availableModes(), OverheadTools.mode(), step));
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (toolKeys.remove(keyCode)) {
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        Overhead.leave(minecraft);
    }

    @Override
    public void removed() {
        OverheadTools.selectedHandler().ifPresent(OverheadTools.Handler::cancel);
        toolDrags.clear();
        cancelledButtons.clear();
        toolKeys.clear();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

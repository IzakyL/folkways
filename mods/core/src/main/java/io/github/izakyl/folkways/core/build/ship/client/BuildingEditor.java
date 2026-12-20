package io.github.izakyl.folkways.core.build.ship.client;

import com.google.gson.JsonObject;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.codeeditor.CodeEditor;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.utils.data.BlockPosFace;
import com.mojang.blaze3d.platform.InputConstants;
import dev.vfyjxf.taffy.style.TaffyPosition;
import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.build.Blueprint;
import io.github.izakyl.folkways.core.build.BlueprintsPage;
import io.github.izakyl.folkways.core.build.StructureNbt;
import io.github.izakyl.folkways.core.build.district.DistrictKind;
import io.github.izakyl.folkways.core.build.district.DistrictPlan;
import io.github.izakyl.folkways.core.build.district.client.DistrictKnobs;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Commission;
import io.github.izakyl.folkways.core.build.draft.DesignPreview;
import io.github.izakyl.folkways.core.build.draft.DesignPreview.Part;
import io.github.izakyl.folkways.core.build.draft.DesignPreview.Samples;
import io.github.izakyl.folkways.core.build.draft.DesignSource;
import io.github.izakyl.folkways.core.build.draft.DesignSource.Instance;
import io.github.izakyl.folkways.core.build.draft.Draft;
import io.github.izakyl.folkways.core.build.draft.DraftTemplate;
import io.github.izakyl.folkways.core.build.draft.Drafting;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.Face;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.ship.RoomPort;
import io.github.izakyl.folkways.core.build.ship.ShipNets;
import io.github.izakyl.folkways.core.build.draft.client.DesignAssistant;
import io.github.izakyl.folkways.core.build.draft.client.DesignLibrary;
import io.github.izakyl.folkways.core.build.draft.client.DesignLibrary.Document;
import io.github.izakyl.folkways.core.build.draft.client.KnobEdits;
import io.github.izakyl.folkways.core.build.draft.client.KnobValues;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.DeskTextures;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntConsumer;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * A scratch world. Parts are taken from the tray and put down with the pointer; the one picked is set in the
 * inspector and moved or sized by its handles, the rest stand as they were drawn. A district fills the view and
 * varies with its seed. Only the local Save buttons write files.
 */
final class BuildingEditor {
    private static final String KEY = "folkways.design.";
    private static final float CARD = 168f;
    private static final float EDGE = 6f;
    private static final int HISTORY = 40;
    // The camera a district is first seen from, and how much of the view it is laid to fill.
    private static final float DISTRICT_YAW = 90f;
    private static final float DISTRICT_PITCH = 52f;
    private static final int DISTRICT_DEPTH = 64;

    private final Minecraft client = Minecraft.getInstance();
    private final EditorLayers layers = new EditorLayers(EnumSet.of(EditorLayers.Layer.WIRING,
        EditorLayers.Layer.EXCLUDED), EnumSet.of(EditorLayers.Layer.EXCLUDED));
    private final ShipScene scene = new ShipScene(false, layers);
    private final TrayDrag drag = new TrayDrag(scene, this::releasePart, this::cancelHeld);
    private final EditorChrome chrome = new EditorChrome("folkways.design", text("title"), layers);
    private final DesignLibrary library = DesignLibrary.read();
    private final DesignCatalogue catalogue = new DesignCatalogue();
    private final UIElement tools = Rows.page();
    private final UIElement materialList = Rows.page();
    private final CodeEditor code = new CodeEditor();
    private final DesignProgram program = new DesignProgram(this::previewProgram, this::saveProgram);
    private Drawn.Ready result;
    private final ShapeHierarchy hierarchy = new ShapeHierarchy(chrome, code, this::source, this::editSource,
        this::replaceSource, this::display, () -> result);
    // Keep the order of instance calls stable when selection changes. Order also determines routing ties.
    private int selected;
    private boolean route = true;
    private final Optional<DesignAssistant> assistant = DesignAssistant.Panel.open();
    private final ArrayDeque<State> undo = new ArrayDeque<>();
    private final Map<BlockPos, Draft.Source> sources = new HashMap<>();
    // Which part each block belongs to: the picked one, a standing one by its index, or the routes.
    private final Map<BlockPos, Integer> owners = new HashMap<>();
    private final Map<Integer, BoundingBox> ownerBounds = new HashMap<>();
    private static final int PICKED = -1;
    private static final int ROUTES = -2;
    private static final int CONFLICT = -3;
    private final Set<DistrictPlan.Cell> excluded = new HashSet<>();
    private final Map<ResourceLocation, Pattern> templates = library.patterns().stream()
        .collect(java.util.stream.Collectors.toUnmodifiableMap(Pattern::id, pattern -> pattern));
    private Samples samples = Samples.DEFAULT;
    private long seed;
    private final List<Placed> parts = new ArrayList<>();
    private final List<BlockPos> points = new ArrayList<>();
    private final UIElement drafts = Rows.page();
    private final Map<ResourceLocation, Script> scripts = new HashMap<>();
    private final Set<ResourceLocation> customPrograms = new HashSet<>();
    private final Window tray;
    private final Window inspector;
    private final Window source;
    private final Window materials;
    private final Window chat;
    private Button reroll;
    private TextField name;

    // The destination belongs to the drawing, not the part selected in it. Undo changes the drawing's
    // contents, but saving it must keep the last file revision for subsequent writes.
    private static final class Drawing {
        private Document file;
        private ResourceLocation rule;
        private Vec3i size;
        private List<BlockPos> path;
    }

    private Drawing drawing = new Drawing();
    private final Map<ResourceLocation, Document> savedPatterns = new HashMap<>();
    private final Map<ResourceLocation, Document> savedDistricts = new HashMap<>();

    private record Script(boolean region, String valid, String buffer) {
    }

    /** A cached evaluation next to the call that produced it. Selecting a part never changes call order. */
    private record Placed(Part part, Instance call) {
    }

    private record State(Drawing drawing, Instance call, boolean region, boolean holding, List<Placed> parts,
            Set<DistrictPlan.Cell> excluded, Samples samples, long seed, int selected, boolean route) {
    }

    private ResourceLocation id;
    private Pattern pattern;
    private DistrictKind district;
    private Blueprint blueprint;
    private Schema schema = Schema.none();
    private Face face = Face.plain();
    private KnobValues values = KnobValues.of(schema);
    private int width;
    private int depth;
    private int height;
    private BlockPos origin = BlockPos.ZERO;
    private Direction facing = Direction.NORTH;
    private List<RoomPort> ports = List.of();
    private Map<BlockPos, Schema.Setting.Count> controls = Map.of();
    private BlockPos anchor = BlockPos.ZERO;
    private Draft current;
    private Draft combined;
    private int total;
    private List<DesignPreview.LotView> lots = List.of();
    private Optional<DistrictPlan.Cell> lot = Optional.empty();
    private int request;
    private String revision;
    private String compiled;
    private boolean path;
    private int point;
    private State settled;
    private boolean holding;
    private BlockPos aimed;
    private Drop pendingDrop;

    private record Drop(BlockPosFace hover, Optional<BlockPos> ground, boolean again) {
    }

    private boolean aimFits;
    private String unrouted;
    // The drawing as it was before the part in hand was taken up; dropping it goes back there without a trace.
    private State tookUp;
    private Set<BlockPos> occupied = Set.of();
    private boolean brush;
    private final Set<DistrictPlan.Cell> stroke = new HashSet<>();
    private boolean strokeAdds;
    private boolean painting;
    private Object said;

    private BuildingEditor() {
        var window = client.getWindow();
        float screenWidth = window.getGuiScaledWidth();
        float screenHeight = window.getGuiScaledHeight();
        float top = EditorChrome.barHeight() + EDGE;
        tray = EditorChrome.tray("editor.design.tray", text("library"), 420);
        inspector = Window.of("editor.design.inspector", text("inspector"), screenWidth - EDGE - CARD, top, CARD,
            Math.min(300, screenHeight - top - 64), 120, 80).anchored();
        float wide = Math.min(340, screenWidth * 0.46f);
        source = Window.of("editor.design.source", text("source"), screenWidth - 2 * EDGE - CARD - wide, top, wide,
            screenHeight - top - EDGE - 30, 180, 120).anchored();
        materials = Window.of("editor.design.materials", text("materials"), screenWidth - 2 * EDGE - CARD - 170,
            top, 170, 200, 110, 70).anchored();
        chat = Window.of("editor.design.assistant", text("assistant"), screenWidth - 2 * EDGE - CARD - 260, top,
            260, screenHeight - top - EDGE - 30, 160, 120).anchored();
    }

    static void open(List<BlueprintsPage.Entry> entries) {
        var editor = new BuildingEditor();
        var mc = editor.client;
        var ui = new ModularUI(UI.of(editor.build(entries), List.of(
            StylesheetManager.INSTANCE.getStylesheetSafe(StylesheetManager.MC),
            StylesheetManager.INSTANCE.getStylesheetSafe(
                ResourceLocation.fromNamespaceAndPath("folkways_core", "lss/desk.lss"))),
            screen -> screen), mc.player);
        mc.setScreen(new EditorSpace(ui, text("title"), mc.screen, editor.scene, editor.chrome, editor.new Keys()));
    }

    private static Component text(String key, Object... args) {
        return Component.translatable(KEY + key, args);
    }

    private static Button button(Component title, Runnable action) {
        Button button = new Button().setText(title);
        button.setOnClick(event -> action.run());
        return button;
    }

    private static Button action(String key, Runnable action) {
        Button button = button(text(key), action);
        Tokens.name(button, KEY + key);
        return button;
    }

    private UIElement build(List<BlueprintsPage.Entry> entries) {
        UIElement root = new UIElement().layout(l -> l.widthPercent(100).heightPercent(100));
        root.addClass("folkways_desk");
        DeskTextures.installPopups(root);
        Tokens.name(root, "folkways_building_editor");
        scene.layout(l -> l.positionType(TaffyPosition.ABSOLUTE).left(0).top(0)
            .widthPercent(100).heightPercent(100));
        scene.style(s -> s.background(new ColorRectTexture(0xFF2A3540)));
        scene.setOnSelected((at, direction) -> select(at));
        scene.onEmpty(this::deselect);
        scene.ground(0);
        Tokens.name(scene, KEY + "scene");

        chrome.menu("file", menu -> {
            menu.item("new", text("new"), this::create);
            menu.item("program", text("program"), this::showProgram);
            menu.item("export_blueprint", text("export_blueprint"), this::exportBlueprint)
                .setActive(district == null && combined != null && !holding);
            menu.item("leave", text("leave"), this::close);
        });
        chrome.menu("edit", menu -> {
            menu.item("undo", text("undo"), "Ctrl+Z", this::undo).setActive(!undo.isEmpty());
            boolean part = active() && district == null && !holding;
            menu.item("duplicate", text("duplicate"), "Ctrl+D", this::duplicate).setActive(part && current != null);
            menu.item("remove", text("remove"), "Del", this::delete).setActive(part);
        });
        chrome.menu("view", menu -> {
            menu.item("fit", text("fit"), "F", this::fit);
            menu.item("hierarchy", text("hierarchy"), hierarchy::toggle);
            menu.item("inspector", text("inspector"), () -> toggle(inspector));
            menu.item("materials", text("materials"), () -> toggle(materials));
            assistant.ifPresent(talk -> menu.item("assistant", text("assistant"), () -> chat(talk))
                .setActive(active() && district == null && writable()));
        });
        chrome.tools(text("library"), () -> toggle(tray));
        reroll = chrome.trail("reroll", text("reroll"), this::reroll);
        reroll.style(s -> s.tooltips(text("reroll.tip")));
        reroll.setDisplay(false);
        name = chrome.name(KEY + "name");
        chrome.trail("save", text("save"), this::save);
        chrome.helpButton();
        chrome.shortcuts(List.of(
            new EditorChrome.Shortcut("WASD", Component.translatable(EditorChrome.KEY + "key.fly")),
            new EditorChrome.Shortcut("Space / Shift", Component.translatable(EditorChrome.KEY + "key.climb")),
            new EditorChrome.Shortcut("MMB / Alt+MMB", Component.translatable(EditorChrome.KEY + "key.pan")),
            new EditorChrome.Shortcut("Wheel", Component.translatable(EditorChrome.KEY + "key.zoom")),
            new EditorChrome.Shortcut("LMB", text("key.place")),
            new EditorChrome.Shortcut("Shift+LMB", Component.translatable(EditorChrome.KEY + "key.again")),
            new EditorChrome.Shortcut("R", text("key.turn")),
            new EditorChrome.Shortcut(text("key.drag").getString(), text("key.handles")),
            new EditorChrome.Shortcut("Ctrl+D", text("key.duplicate")),
            new EditorChrome.Shortcut("Del", Component.translatable(EditorChrome.KEY + "key.delete")),
            new EditorChrome.Shortcut("Esc / RMB", Component.translatable(EditorChrome.KEY + "key.cancel")),
            new EditorChrome.Shortcut("B", text("key.brush")),
            new EditorChrome.Shortcut("X", Component.translatable(EditorChrome.KEY + "key.wiring")),
            new EditorChrome.Shortcut("F", Component.translatable(EditorChrome.KEY + "key.fit")),
            new EditorChrome.Shortcut("Ctrl+Z", Component.translatable(EditorChrome.KEY + "key.undo")),
            new EditorChrome.Shortcut("?", Component.translatable(EditorChrome.KEY + "key.help"))));

        var box = Rows.fills(Rows.box());
        var list = Rows.page().layout(l -> l.gapAll(1));
        list.addChildren(drafts);
        for (var entry : entries) {
            if (entry.file() != null) {
                Runnable load = () -> load(entry);
                Button row = catalogue.add(text("blueprints"), entry.id(), new ItemStack(Items.PAPER), entry.name(),
                    () -> blueprint != null && entry.id().equals(id));
                drag.bind(row, dragged -> pick(load, dragged));
            }
        }
        library.districts().keySet().stream().sorted().forEach(key -> {
            Component label = Component.translatableWithFallback("folkways.district.kind." + Tokens.of(key), key.getPath());
            addDistrict(key, label);
        });
        for (Pattern item : library.patterns()) {
            var key = item.id();
            ItemStack icon = key.getPath().startsWith("ship_") ? ShipLook.icon(key)
                : new ItemStack(item.accepts().contains(Hint.PATH) ? Items.RAIL : Items.BRICKS);
            addPattern(key, icon, word(item.face(), Face.TITLE, Component.literal(key.getPath())));
        }
        TextField search = catalogue.populate(list);
        box.addScrollViewChild(list);
        tray.body().addChildren(search, box);

        var inside = Rows.fills(Rows.box());
        inside.addScrollViewChild(tools);
        inspector.body().addChildren(inside);

        Tokens.name(code, KEY + "code");
        DesignProgram.configureCode(code);
        code.setLinesResponder(lines -> {
            Script draft = scripts.get(id);
            if (draft != null) {
                scripts.put(id, new Script(draft.region(), compiled, String.join("\n", lines)));
                revision = null;
            }
        });
        source.body().addChildren(code, Rows.actions(action("preview", () -> apply(null)),
            action("save_source", this::saveSource), action("back", source::close)));

        var counted = Rows.fills(Rows.box());
        counted.addScrollViewChild(materialList);
        materials.body().addChildren(counted);

        root.addChildren(scene, tray.frame(), inspector.frame(), source.frame(), materials.frame(), chat.frame(),
            hierarchy.frame(), program.frame(), scene.wiring.controls, chrome.root);
        root.addEventListener(UIEvents.TICK, event -> tick());
        layers.listen(this::display);
        hierarchy.toggle();
        scene.frameFresh(new BoundingBox(-8, 0, -8, 8, 4, 8));
        display();
        panel();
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
        if (client.screen instanceof EditorSpace space && space.scene == scene) {
            space.onClose();
        }
    }

    private Component word(Face dictionary, String key, Component fallback) {
        return dictionary.word(client.options.languageCode, key).<Component>map(Component::literal).orElse(fallback);
    }

    private static Component category(ResourceLocation id) {
        String path = id.getPath();
        int slash = path.indexOf('/');
        if (slash > 0) {
            String folder = path.substring(0, slash);
            return Component.translatableWithFallback("folkways.district.choice.style." + folder, folder);
        }
        if (path.startsWith("ship_")) {
            return Component.translatable("folkways.ship_editor.rooms");
        }
        return text(path.startsWith("district_") ? "district_parts" : "patterns");
    }

    // ------------------------------------------------------------------------------------------- the library

    private void addDistrict(ResourceLocation key, Component label) {
        Button row = catalogue.add(text("districts"), key, new ItemStack(Items.MAP), label,
            () -> district != null && key.equals(id));
        row.setOnClick(event -> openDistrict(key));
        Tokens.name(row, KEY + "district." + Tokens.of(key));
    }

    private void addPattern(ResourceLocation key, ItemStack icon, Component label) {
        Runnable load = () -> compile(key, false, document(key, false).map(Document::source)
            .orElseGet(() -> library.sources().get(key)));
        Button row = catalogue.add(category(key), key, icon, label,
            () -> district == null && blueprint == null && key.equals(id));
        drag.bind(row, dragged -> pick(load, dragged));
        Tokens.name(row, KEY + "pattern." + Tokens.of(key));
    }

    private Optional<Document> document(ResourceLocation key, boolean region) {
        Document saved = (region ? savedDistricts : savedPatterns).get(key);
        return saved != null ? Optional.of(saved) : library.document(key, region);
    }

    private boolean writable() {
        return scripts.containsKey(id) || document(id, district != null).isPresent();
    }

    private void beginDrawing() {
        var next = new Drawing();
        next.file = document(id, district != null).orElse(null);
        next.rule = id;
        next.size = new Vec3i(width, height, depth);
        next.path = path ? List.copyOf(points) : List.of();
        switchDrawing(next);
    }

    private void switchDrawing(Drawing next) {
        if (next.file != null) {
            name.setValue(next.file.name(), false);
        } else if (drawing.file != null && name.getValue().equals(drawing.file.name())) {
            name.setValue("", false);
        }
        drawing = next;
    }

    private void create() {
        String template = """
            knobs = [count("height", 1, 32, default = 5)]

            def draw(site):
                return [part("pillar", site.zone.sized(width = 1, height = site.count("height"), depth = 1),
                    ["minecraft:stone_bricks"])]
            """;
        pick(() -> startDraft(false, template, new CompoundTag()), false);
    }

    private void startDraft(boolean region, String text, CompoundTag saved) {
        ResourceLocation key = ResourceLocation.fromNamespaceAndPath("local", "draft_" + UUID.randomUUID());
        compile(key, region, text, saved);
        scripts.put(key, new Script(region, text, text));
        int number = scripts.size();
        Button pick = EditorRail.entry(new ItemStack(Items.WRITABLE_BOOK), text("draft", number));
        if (region) {
            pick.setOnClick(event -> pick(() -> openDraft(key), false));
        } else {
            drag.bind(pick, dragged -> pick(() -> openDraft(key), dragged));
        }
        Tokens.name(pick, KEY + "draft." + number);
        drafts.addChildren(pick);
    }

    private void openDraft(ResourceLocation key) {
        Script draft = scripts.get(key);
        compile(key, draft.region(), draft.valid());
        scripts.put(key, draft);
        code.setValue(draft.buffer().split("\\R", -1), false);
    }

    /**
     * Takes a part from the tray: into the hand when the drawing has others, straight onto the ground when it is
     * empty. Whatever was picked before stays where it stood.
     */
    private boolean pick(Runnable load, boolean dragged) {
        if (pendingProgram()) {
            return false;
        }
        State before = state();
        if (district != null) {
            parts.clear();
            clearCurrent();
        } else if (holding) {
            clearCurrent();
        } else {
            freeze();
        }
        try {
            load.run();
        } catch (RuntimeException error) {
            restore(before);
            failure(error);
            return false;
        }
        defaults();
        selected = parts.size();
        if (parts.isEmpty()) {
            route = true;
            beginDrawing();
        }
        holding = dragged || !parts.isEmpty();
        origin = BlockPos.ZERO;
        aimed = null;
        record(before);
        tookUp = holding ? before : null;
        if (!holding) {
            scene.unframe();
        }
        redraw();
        panel();
        if (!holding) {
            inspector.open();
        } else if (!dragged) {
            chrome.toast(text("held"), EditorChrome.Tone.INFO);
        }
        return true;
    }

    private void openDistrict(ResourceLocation key) {
        if (pendingProgram()) {
            return;
        }
        State before = state();
        try {
            String text = document(key, true).map(Document::source).orElseGet(() -> library.districts().get(key));
            parts.clear();
            clearCurrent();
            compile(key, true, text);
        } catch (RuntimeException error) {
            restore(before);
            failure(error);
            return;
        }
        defaults();
        beginDrawing();
        holding = false;
        origin = BlockPos.ZERO;
        fill();
        record(before);
        redraw();
        panel();
    }

    // A district is laid to fill the view as it first opens; after that only its handles size it.
    private void fill() {
        double aspect = scene.aspect();
        depth = DISTRICT_DEPTH;
        width = Math.clamp(Math.round(DISTRICT_DEPTH * aspect * 0.86), 32, 160);
        scene.frameAlong(new BoundingBox(0, 0, 0, width - 1, 6, depth - 1), DISTRICT_YAW, DISTRICT_PITCH);
    }

    private void compile(ResourceLocation key, boolean region, String text) {
        compile(key, region, text, new CompoundTag());
    }

    private void compile(ResourceLocation key, boolean region, String text, CompoundTag saved) {
        DistrictKind nextDistrict = region ? library.district(key, text) : null;
        Pattern nextPattern = region ? null : library.pattern(key, text);
        Schema nextSchema = region ? nextDistrict.knobs() : nextPattern.knobs();
        KnobValues nextValues = KnobValues.restore(nextSchema, saved);
        id = key;
        district = nextDistrict;
        pattern = nextPattern;
        blueprint = null;
        schema = nextSchema;
        values = nextValues;
        face = region ? district.face() : pattern.face();
        compiled = text;
        scripts.replace(key, new Script(region, text, text));
        code.setValue(text.split("\\R", -1), false);
    }

    private void load(BlueprintsPage.Entry entry) {
        blueprint = StructureNbt.toBlueprint(entry.file(), client.level.registryAccess(), UUID.randomUUID(),
            entry.name().getString(), 0, StructureNbt.AirMeaning.UNCONSTRAINED,
            FolkwaysConfig.maxBuildCells()).orElseThrow();
        id = entry.id();
        pattern = null;
        district = null;
        compiled = "";
        schema = Schema.none();
        values = KnobValues.of(schema);
        face = Face.plain();
    }

    private void clearCurrent() {
        id = null;
        pattern = null;
        district = null;
        blueprint = null;
        schema = Schema.none();
        values = KnobValues.of(schema);
        face = Face.plain();
        compiled = "";
        current = null;
        result = null;
        ports = List.of();
        controls = Map.of();
        holding = false;
        lot = Optional.empty();
        brush(false);
    }

    private void defaults() {
        values = KnobValues.restore(schema, values.save(schema));
        width = depth = 24;
        height = 16;
        facing = Direction.NORTH;
        if (pattern != null) {
            pattern.footprint().ifPresent(foot -> {
                width = foot.width().min();
                depth = foot.depth().min();
            });
        }
        points.clear();
        points.add(BlockPos.ZERO);
        points.add(new BlockPos(47, 0, 0));
        point = 1;
        path = pattern != null && !pattern.accepts().contains(Hint.ZONE);
        excluded.clear();
        samples = Samples.DEFAULT;
        seed = 0;
        lot = Optional.empty();
    }

    // ------------------------------------------------------------------------------------------- the state

    private boolean active() {
        return id != null || blueprint != null;
    }

    private Instance call() {
        return active() ? instance(origin) : null;
    }

    private Instance instance(BlockPos at) {
        String body = blueprint != null || district == null && !writable() && compiled.equals(Patterns.sources().get(id))
            ? null : compiled;
        return new Instance(id, body, blueprint, values.save(schema), new Vec3i(width, height, depth),
            at, facing, path ? points : List.of());
    }

    private State state() {
        return new State(drawing, call(), district != null, holding, List.copyOf(parts), Set.copyOf(excluded),
            samples, seed, selected, route);
    }

    private void restore(State saved) {
        if (drawing != saved.drawing()) {
            switchDrawing(saved.drawing());
        }
        parts.clear();
        parts.addAll(saved.parts());
        excluded.clear();
        excluded.addAll(saved.excluded());
        selected = saved.selected();
        route = saved.route();
        samples = saved.samples();
        seed = saved.seed();
        holding = saved.holding();
        restore(saved.call(), saved.region());
    }

    private void restore(Instance spec, boolean region) {
        if (spec == null) {
            clearCurrent();
            return;
        }
        if (spec.blueprint() != null) {
            blueprint = spec.blueprint();
            id = spec.id();
            pattern = null;
            district = null;
            compiled = "";
            schema = Schema.none();
            values = KnobValues.of(schema);
            face = Face.plain();
        } else {
            String body = spec.source() != null ? spec.source() : library.sources().get(spec.id());
            if (body == null) {
                throw new IllegalArgumentException(spec.id().toString());
            }
            if (!spec.id().equals(id) || !body.equals(compiled) || region != (district != null)) {
                compile(spec.id(), region, body, spec.knobs());
            } else {
                values = KnobValues.restore(schema, spec.knobs());
            }
        }
        width = spec.size().getX();
        depth = spec.size().getZ();
        height = spec.size().getY();
        origin = spec.origin();
        facing = spec.facing();
        points.clear();
        path = !spec.path().isEmpty();
        points.addAll(path ? spec.path() : List.of(BlockPos.ZERO, new BlockPos(47, 0, 0)));
        point = Math.clamp(point, 0, points.size() - 1);
    }

    private void record(State before) {
        undo.push(before);
        while (undo.size() > HISTORY) {
            undo.removeLast();
        }
    }

    private void undo() {
        if (pendingProgram() || undo.isEmpty()) {
            return;
        }
        State saved = undo.pop();
        try {
            restore(saved);
        } catch (RuntimeException error) {
            failure(error);
            return;
        }
        chrome.settled();
        reroll.setDisplay(district != null);
        redraw();
        panel();
    }

    private void change(Runnable edit) {
        if (pendingProgram()) {
            return;
        }
        State before = state();
        edit.run();
        if (before.call() != null && active() && !before.call().knobs().equals(values.save(schema))) {
            rewriteKnobs(before);
            return;
        }
        record(before);
        redraw();
        panel();
    }

    // An edit that only moves what is already drawn: nothing is drawn again.
    private void move(Runnable edit) {
        if (pendingProgram()) {
            return;
        }
        State before = state();
        edit.run();
        record(before);
        display();
        panel();
    }

    // The picked part stands among the others as drawn, and nothing is picked.
    private void freeze() {
        if (!active() || district != null || holding) {
            return;
        }
        if (current != null) {
            parts.add(selected, new Placed(new Part(current, origin, placedPorts(origin)), call()));
        }
        clearCurrent();
    }

    private List<RoomPort> placedPorts(BlockPos at) {
        return ports.stream().map(port -> port.placed(at, Rotation.NONE)).toList();
    }

    // ------------------------------------------------------------------------------------------- drawing

    private void redraw() {
        redraw(null);
    }

    private void redraw(BlockPos previousCorner) {
        int ticket = ++request;
        pendingDrop = null;
        result = null;
        scene.handles(Map.of());
        revision = null;
        current = null;
        combined = null;
        ports = List.of();
        controls = Map.of();
        reroll.setDisplay(district != null);
        if (!active()) {
            chrome.busy(false);
            display();
            return;
        }
        chrome.busy(true);
        CompletableFuture<Drawn> drawing;
        Commission site = null;
        AtomicReference<List<DesignPreview.LotView>> drawnLots = new AtomicReference<>(List.of());
        try {
            if (pattern != null) {
                Hint hint = path ? new Hint.Path(points)
                    : new Hint.Zone(BlockPos.ZERO, new BlockPos(width - 1, height - 1, depth - 1));
                site = new Commission(hint, Chosen.of(schema, values), DesignPreview.FLOOR, facing,
                    Patterns.seedOf(pattern, hint));
                drawing = Drafting.draw(pattern, site);
            } else if (district != null) {
                var kind = district;
                var knobs = values.save(schema);
                int w = width;
                int d = depth;
                var cells = Set.copyOf(excluded);
                var chosen = samples;
                long rolled = seed;
                drawing = Drafting.prepare(() -> {
                    var laid = DesignPreview.district(kind, knobs, w, d, cells, chosen, templates, rolled);
                    drawnLots.set(laid.lots());
                    return new Drawn.Ready(BlockPos.ZERO, laid.draft());
                });
            } else {
                drawing = CompletableFuture.completedFuture(new Drawn.Ready(BlockPos.ZERO,
                    DesignPreview.blueprint(blueprint)));
            }
        } catch (RuntimeException error) {
            failure(error);
            return;
        }
        Commission captured = site;
        drawing.whenCompleteAsync((result, error) -> {
            if (ticket != request || !(client.screen instanceof EditorSpace space && space.scene == scene)) {
                return;
            }
            chrome.busy(false);
            if (error != null) {
                failure(error);
            } else if (result instanceof Drawn.Refused refused) {
                chrome.toast(refused.component(), EditorChrome.Tone.BAD);
                display();
            } else if (result instanceof Drawn.Ready ready) {
                if (!ready.missing().isEmpty()) {
                    chrome.toast(text("error", ready.missing().toString()), EditorChrome.Tone.BAD);
                    return;
                }
                try {
                    if (pattern != null && parts.isEmpty() && !holding && origin.equals(BlockPos.ZERO)) {
                        var parsed = DesignSource.parse(compiled);
                        if (parsed.isPresent()) {
                            unpack(parsed.get(), ready);
                            redraw();
                            return;
                        }
                    }
                    // A scope can move the minimum corner. Keep the program's coordinate frame fixed in view.
                    if (previousCorner != null) {
                        origin = origin.offset(ready.corner().subtract(previousCorner));
                    }
                    this.result = ready;
                    current = ready.draft();
                    lots = drawnLots.get();
                    if (captured != null) {
                        controls(captured, ready);
                    }
                    display();
                    panel();
                    if (pendingDrop != null) {
                        placeDrop(pendingDrop);
                    }
                } catch (RuntimeException failure) {
                    current = null;
                    failure(failure);
                }
            }
        }, client);
    }

    private void controls(Commission site, Drawn.Ready ready) {
        anchor = site.hint().anchor().subtract(ready.corner());
        var size = current.extent().size();
        BoundingBox bounds = BoundingBox.fromCorners(BlockPos.ZERO, BlockPos.ZERO.offset(size).offset(-1, -1, -1));
        ports = pattern.portsAt(site).stream().map(port -> port.placed(anchor, Rotation.NONE)).toList();
        for (var port : ports) {
            if (!bounds.isInside(port.at()) || bounds.isInside(port.at().relative(port.face()))) {
                throw new IllegalArgumentException(port.id());
            }
        }
        Map<BlockPos, Schema.Setting.Count> found = new HashMap<>();
        pattern.controls(site).forEach((pos, setting) -> {
            BlockPos at = anchor.offset(pos);
            if (!bounds.inflatedBy(16).isInside(at)) {
                throw new IllegalArgumentException(setting.key());
            }
            found.put(at, setting);
        });
        controls = found;
    }

    // Lays every part's blocks, the routes between their ports, and the picked part's handles.
    private void display() {
        var placed = new ArrayList<Part>();
        owners.clear();
        sources.clear();
        for (Placed part : parts) {
            placed.add(part.part());
        }
        boolean shown = current != null && !holding;
        if (shown) {
            placed.add(district == null ? selected : 0,
                new Part(current, origin, district == null ? placedPorts(origin) : List.of()));
        }
        int count = placed.size();
        boolean wired = district == null && route && placed.stream().anyMatch(part -> !part.ports().isEmpty());
        var terminals = ShipNets.ports(placed);
        combined = null;
        if (placed.isEmpty()) {
            scene.wiring.update(List.of(), Map.of());
            unrouted = null;
        } else {
            try {
                var composition = DesignPreview.compose(placed, wired, net.neoforged.fml.ModList.get()::isLoaded);
                combined = composition.draft();
                scene.wiring.update(composition.nets(), terminals);
                DesignPreview.wiring(composition.nets()).ifPresent(placed::add);
                unrouted = null;
            } catch (RuntimeException failed) {
                scene.wiring.update(List.of(), terminals);
                String reason = String.valueOf(failed.getMessage());
                if (!reason.equals(unrouted)) {
                    chrome.toast(text("program.invalid", reason), EditorChrome.Tone.BAD);
                }
                unrouted = reason;
            }
        }
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        ownerBounds.clear();
        for (int index = 0; index < placed.size(); index++) {
            Part part = placed.get(index);
            int owner = index >= count ? ROUTES : shown && index == selected ? PICKED
                : shown && index > selected ? index - 1 : index;
            var size = part.draft().extent().size();
            ownerBounds.put(owner, BoundingBox.fromCorners(part.origin(), part.origin().offset(size).offset(-1, -1, -1)));
            for (var cell : part.draft().cells()) {
                if (!cell.state().isAir()) {
                    BlockPos at = cell.offset().offset(part.origin());
                    blocks.put(at, cell.state());
                    sources.put(at, cell.source());
                    if (owners.putIfAbsent(at, owner) != null) {
                        owners.put(at, CONFLICT);
                    }
                }
            }
        }
        occupied = Set.copyOf(blocks.keySet());
        total = blocks.size();
        scene.focus(scene.wiring.routed());
        var names = new ArrayList<>(parts.stream().map(part -> part.call().id().getPath()).toList());
        if (shown && district == null) {
            names.add(selected, id.getPath());
        }
        for (int i = 0; i < names.size(); i++) {
            String label = names.get(i);
            String call = "part_" + (i + 1);
            names.set(i, label.startsWith("draft_") ? call : call + " · " + label);
        }
        hierarchy.parts(names, shown && district == null ? selected : -1, this::pickInstance);
        hierarchy.show(id, shown && pattern != null ? result : null, origin, compiled, anchor);
        scene.ground(district != null ? 1 : 0);
        scene.handles(handles());
        scene.show(blocks, List.of(), List.of());
        zones();
        pickedBox();
        if (unrouted == null) {
            summary();
        } else {
            chrome.summary(text("program.invalid", unrouted));
        }
        if (program.visible() && !program.dirty()) {
            refreshProgram();
        }
        if (holding) {
            aimed = null;
            aim();
        } else {
            scene.noGhost();
        }
        scene.tool(holding ? new Placing() : brush ? new Brush() : null);
        fillMaterials();
        settled = state();
    }

    private void summary() {
        if (district != null) {
            chrome.summary(text("area.size", width, depth, width * depth, seed));
        } else if (total == 0) {
            chrome.summary(text("empty"));
        } else {
            chrome.summary(text("blocks", total));
        }
    }

    private void pickedBox() {
        if (district != null) {
            scene.picked(lot.flatMap(this::lotView).map(view -> new BoundingBox(view.rect().x(), 0, view.rect().z(),
                view.rect().x() + view.rect().width() - 1, 1, view.rect().z() + view.rect().depth() - 1)),
                Optional.empty());
        } else if (current != null && !holding) {
            scene.picked(Optional.of(hierarchy.bounds().orElseGet(this::bounds)), Optional.empty());
        } else {
            scene.picked(Optional.empty(), Optional.empty());
        }
    }

    private BoundingBox bounds() {
        var size = current.extent().size();
        return BoundingBox.fromCorners(origin, origin.offset(size).offset(-1, -1, -1));
    }

    // The picked part's arrows, one along each axis it moves on, and knobs on the faces it grows from; a district's
    // two far edges; a pattern's own controls.
    private Map<BlockPos, ShipScene.Handle> handles() {
        Map<BlockPos, ShipScene.Handle> handles = new HashMap<>();
        if (district != null) {
            BoundingBox area = new BoundingBox(0, 0, 0, width - 1, 0, depth - 1);
            handles.put(new BlockPos(width + 1, 0, depth / 2), new ShipScene.Handle(Direction.EAST,
                ShipScene.Grip.SIZE, area, steps -> change(() -> width = Math.clamp(width + steps, 8, 256))));
            handles.put(new BlockPos(width / 2, 0, depth + 1), new ShipScene.Handle(Direction.SOUTH,
                ShipScene.Grip.SIZE, area, steps -> change(() -> depth = Math.clamp(depth + steps, 8, 256))));
            return handles;
        }
        if (current == null || holding) {
            return handles;
        }
        if (hierarchy.busy()) {
            return hierarchy.handles();
        }
        BoundingBox box = bounds();
        int midX = (box.minX() + box.maxX()) / 2;
        int midY = (box.minY() + box.maxY()) / 2;
        int midZ = (box.minZ() + box.maxZ()) / 2;
        if (path) {
            BlockPos at = points.get(point).offset(origin).subtract(points.getFirst());
            BoundingBox spot = BoundingBox.fromCorners(at, at);
            handles.put(at.east(3), new ShipScene.Handle(Direction.EAST, ShipScene.Grip.MOVE, spot,
                steps -> movePoint(new BlockPos(steps, 0, 0))));
            handles.put(at.above(3), new ShipScene.Handle(Direction.UP, ShipScene.Grip.MOVE, spot,
                steps -> movePoint(new BlockPos(0, steps, 0))));
            handles.put(at.south(3), new ShipScene.Handle(Direction.SOUTH, ShipScene.Grip.MOVE, spot,
                steps -> movePoint(new BlockPos(0, 0, steps))));
        } else {
            handles.put(new BlockPos(box.maxX() + 3, midY, midZ), new ShipScene.Handle(Direction.EAST,
                ShipScene.Grip.MOVE, box, steps -> move(() -> origin = origin.east(steps))));
            handles.put(new BlockPos(midX, box.maxY() + 3, midZ), new ShipScene.Handle(Direction.UP,
                ShipScene.Grip.MOVE, box, steps -> move(() -> origin = origin.above(steps))));
            handles.put(new BlockPos(midX, midY, box.maxZ() + 3), new ShipScene.Handle(Direction.SOUTH,
                ShipScene.Grip.MOVE, box, steps -> move(() -> origin = origin.south(steps))));
            if (pattern != null) {
                handles.put(new BlockPos(box.maxX() + 1, box.minY(), midZ), new ShipScene.Handle(Direction.EAST,
                    ShipScene.Grip.SIZE, box, steps -> change(() -> width = Math.clamp(width + steps, 1, 128))));
                handles.put(new BlockPos(midX, box.minY(), box.maxZ() + 1), new ShipScene.Handle(Direction.SOUTH,
                    ShipScene.Grip.SIZE, box, steps -> change(() -> depth = Math.clamp(depth + steps, 1, 128))));
                handles.put(new BlockPos(midX, box.maxY() + 1, box.minZ()), new ShipScene.Handle(Direction.UP,
                    ShipScene.Grip.SIZE, box, steps -> change(() -> height = Math.clamp(height + steps, 1, 128))));
            }
        }
        controls.forEach((at, setting) -> {
            BlockPos placed = at.offset(origin);
            handles.putIfAbsent(placed, new ShipScene.Handle(Direction.UP, ShipScene.Grip.SIZE,
                BoundingBox.fromCorners(placed, placed), steps -> change(() ->
                    values.set(setting, values.count(setting.key()) + steps))));
        });
        return handles;
    }

    private void movePoint(BlockPos by) {
        change(() -> points.set(point, points.get(point).offset(by)));
    }

    private void zones() {
        List<ShipScene.Zone> marked = new ArrayList<>();
        if (district != null && layers.on(EditorLayers.Layer.EXCLUDED)) {
            for (var cell : excluded) {
                marked.add(new ShipScene.Zone(new BoundingBox(cell.x(), 0, cell.z(), cell.x(), 0, cell.z()),
                    ShipLook.CLASH, 0.38f));
            }
        }
        for (var cell : stroke) {
            marked.add(new ShipScene.Zone(new BoundingBox(cell.x(), 0, cell.z(), cell.x(), 0, cell.z()),
                strokeAdds ? ShipLook.PICKED : ShipLook.GOOD, 0.6f));
        }
        marked.addAll(hierarchy.zones());
        scene.zones(marked);
    }

    private void fit() {
        if (district != null) {
            scene.frame(new BoundingBox(0, 0, 0, width - 1, 6, depth - 1));
            return;
        }
        BoundingBox.encapsulatingPositions(sources.keySet()).ifPresent(scene::frame);
    }

    // ----------------------------------------------------------------------------------------------- holding

    // Where the held part would stand: against the face of the block under the pointer, or on the ground.
    private void aim() {
        if (!holding || current == null) {
            scene.noGhost();
            return;
        }
        aim(scene.getLastHoverPosFace(), scene.groundUnderPointer());
    }

    private void aim(BlockPosFace hover, Optional<BlockPos> ground) {
        var size = current.extent().size();
        BlockPos at;
        if (hover != null && occupied.contains(hover.pos())) {
            // Beside the face pointed at, standing on the hovered block's level; clear() then lifts it off any block.
            Direction side = hover.facing();
            BlockPos next = hover.pos().relative(side);
            at = switch (side) {
                case UP -> next.offset(-size.getX() / 2, 0, -size.getZ() / 2);
                case DOWN -> next.offset(-size.getX() / 2, -size.getY() + 1, -size.getZ() / 2);
                case EAST -> new BlockPos(next.getX(), hover.pos().getY(), next.getZ() - size.getZ() / 2);
                case WEST -> new BlockPos(next.getX() - size.getX() + 1, hover.pos().getY(),
                    next.getZ() - size.getZ() / 2);
                case SOUTH -> new BlockPos(next.getX() - size.getX() / 2, hover.pos().getY(), next.getZ());
                case NORTH -> new BlockPos(next.getX() - size.getX() / 2, hover.pos().getY(),
                    next.getZ() - size.getZ() + 1);
            };
            // Beside a part, it lines up with that part's footing and row, the way a street of houses stands.
            BoundingBox beside = ownerBounds.get(owners.get(hover.pos()));
            // On top or below, a part as wide or as deep as the one under it stacks square on it along that side.
            if (beside != null && side.getAxis() == Direction.Axis.X) {
                at = new BlockPos(at.getX(), beside.minY(), beside.minZ());
            } else if (beside != null && side.getAxis() == Direction.Axis.Z) {
                at = new BlockPos(beside.minX(), beside.minY(), at.getZ());
            } else if (beside != null) {
                at = new BlockPos(size.getX() == beside.getXSpan() ? beside.minX() : at.getX(), at.getY(),
                    size.getZ() == beside.getZSpan() ? beside.minZ() : at.getZ());
            }
        } else {
            if (ground.isEmpty()) {
                aimed = null;
                scene.noGhost();
                return;
            }
            at = ground.get().offset(-size.getX() / 2, 0, -size.getZ() / 2);
        }
        at = clear(at, size);
        if (at.equals(aimed)) {
            return;
        }
        aimed = at;
        Map<BlockPos, BlockState> cells = new HashMap<>();
        boolean fits = true;
        for (var cell : current.cells()) {
            if (!cell.state().isAir()) {
                BlockPos placed = cell.offset().offset(at);
                cells.put(placed, cell.state());
                fits &= !occupied.contains(placed);
            }
        }
        aimFits = fits;
        scene.ghost(cells, fits);
    }

    // Slides a part whose blocks would land on another part's out the shortest way past that part, until no block
    // collides or it gives up; boxes alone may overlap, since many parts are mostly air.
    private BlockPos clear(BlockPos at, Vec3i size) {
        List<BlockPos> solid = current.cells().stream().filter(cell -> !cell.state().isAir())
            .map(Draft.Cell::offset).toList();
        for (int round = 0; round < 6; round++) {
            BlockPos from = at;
            Optional<BoundingBox> hit = solid.stream().map(cell -> cell.offset(from))
                .map(owners::get).filter(owner -> owner != null && owner != ROUTES)
                .map(ownerBounds::get).filter(java.util.Objects::nonNull).findFirst();
            if (hit.isEmpty()) {
                return at;
            }
            BoundingBox box = BoundingBox.fromCorners(at, at.offset(size).offset(-1, -1, -1));
            BoundingBox other = hit.get();
            int east = other.maxX() + 1 - box.minX();
            int west = other.minX() - 1 - box.maxX();
            int south = other.maxZ() + 1 - box.minZ();
            int north = other.minZ() - 1 - box.maxZ();
            int alongX = Math.abs(east) < Math.abs(west) ? east : west;
            int alongZ = Math.abs(south) < Math.abs(north) ? south : north;
            at = Math.abs(alongX) <= Math.abs(alongZ) ? at.offset(alongX, 0, 0) : at.offset(0, 0, alongZ);
        }
        return at;
    }

    private void releasePart() {
        if (!holding) {
            return;
        }
        // Preserve the release target even when the pattern finishes drawing after the pointer moves.
        var drop = new Drop(scene.getLastHoverPosFace(), scene.groundUnderPointer(), Screen.hasShiftDown());
        if (current == null) {
            pendingDrop = drop;
        } else {
            placeDrop(drop);
        }
    }

    private void placeDrop(Drop drop) {
        pendingDrop = null;
        aim(drop.hover(), drop.ground());
        if (aimed == null || !aimFits || pendingProgram()) {
            cancelHeld();
            return;
        }
        putDown(drop.again());
    }

    private final class Placing implements ShipScene.Tool {
        @Override
        public boolean down(int button) {
            if (button == 1) {
                cancelHeld();
                return true;
            }
            if (button != 0 || current == null || aimed == null) {
                return button == 0;
            }
            if (!aimFits) {
                chrome.toast(text("held.overlap"), EditorChrome.Tone.BAD);
                return true;
            }
            if (!pendingProgram()) {
                putDown(Screen.hasShiftDown());
            }
            return true;
        }
    }

    private void putDown(boolean again) {
        // Picking up and placing a part is one edit. Each subsequent Shift placement gets its own step.
        if (tookUp == null || undo.peek() != tookUp) {
            record(state());
        }
        tookUp = null;
        if (again) {
            parts.add(new Placed(new Part(current, aimed, placedPorts(aimed)), instance(aimed)));
            selected = parts.size();
        } else {
            origin = aimed;
            holding = false;
            inspector.open();
        }
        display();
        panel();
    }

    private void cancelHeld() {
        if (!holding) {
            return;
        }
        if (tookUp != null && undo.peek() == tookUp) {
            undo.pop();
            restore(tookUp);
            tookUp = null;
            redraw();
        } else {
            clearCurrent();
            display();
        }
        panel();
    }

    // ------------------------------------------------------------------------------------------- picking

    private void select(BlockPos at) {
        if (district != null) {
            lot = lots.stream().filter(view -> inside(view.rect(), at.getX(), at.getZ()))
                .map(DesignPreview.LotView::key).findFirst();
            pickedBox();
            panel();
            if (lot.isPresent()) {
                inspector.open();
            }
            return;
        }
        Integer owner = owners.get(at);
        if (owner != null && owner == CONFLICT) {
            chrome.toast(text("program.conflict"), EditorChrome.Tone.BAD);
            return;
        }
        if (owner != null && owner == ROUTES) {
            showProgram();
            return;
        }
        if (owner == null) {
            return;
        }
        if (owner == PICKED) {
            hierarchy.pick(at);
            inspector.open();
            panel();
        } else {
            pickInstance(current != null && owner >= selected ? owner + 1 : owner);
        }
    }

    private void pickInstance(int index) {
        if (holding || district != null || current == null && active() || pendingProgram()) {
            return;
        }
        if (current != null && index == selected) {
            inspector.open();
            return;
        }
        State before = state();
        try {
            freeze();
            selected = index;
            restore(parts.remove(index).call(), false);
        } catch (RuntimeException error) {
            restore(before);
            failure(error);
            return;
        }
        redraw();
        inspector.open();
        panel();
    }

    private static boolean inside(DistrictPlan.Rect rect, int x, int z) {
        return x >= rect.x() && x < rect.x() + rect.width() && z >= rect.z() && z < rect.z() + rect.depth();
    }

    private void deselect() {
        if (district != null) {
            lot = Optional.empty();
            pickedBox();
            panel();
            return;
        }
        if (current == null || holding) {
            return;
        }
        freeze();
        display();
        panel();
    }

    private void delete() {
        if (hierarchy.busy()) {
            hierarchy.refuseWhole();
            return;
        }
        if (district != null || !active() || holding) {
            return;
        }
        change(this::clearCurrent);
    }

    // A copy of the picked part in hand, set as it is; the part itself stays where it stands.
    private void duplicate() {
        if (hierarchy.busy()) {
            hierarchy.refuseWhole();
            return;
        }
        if (district != null || current == null || holding) {
            return;
        }
        // The copy goes down flush to the east and is picked, so a row is laid by pressing it again.
        change(() -> {
            parts.add(selected, new Placed(new Part(current, origin, placedPorts(origin)), call()));
            selected = parts.size();
            origin = origin.east(current.extent().size().getX());
        });
    }

    private void turn() {
        if (hierarchy.busy()) {
            hierarchy.refuseWhole();
            return;
        }
        if (district != null || !active()) {
            return;
        }
        if (blueprint != null) {
            transform(Rotation.CLOCKWISE_90, Mirror.NONE);
            return;
        }
        change(() -> facing = facing.getClockWise());
        aimed = null;
    }

    private Optional<DesignPreview.LotView> lotView(DistrictPlan.Cell key) {
        return lots.stream().filter(view -> view.key().equals(key)).findFirst();
    }

    // ----------------------------------------------------------------------------------------- districts

    private void reroll() {
        if (district != null) {
            change(() -> seed = new java.util.Random().nextLong());
        }
    }

    private void brush(boolean on) {
        brush = on;
        stroke.clear();
        painting = false;
        scene.tool(holding ? new Placing() : brush ? new Brush() : null);
    }

    // Paints excluded cells while held down; the stroke is applied at once when the button comes up.
    private final class Brush implements ShipScene.Tool {
        @Override
        public boolean down(int button) {
            if (button == 1) {
                brush(false);
                panel();
                return true;
            }
            Optional<DistrictPlan.Cell> cell = cellUnderPointer();
            if (button != 0 || cell.isEmpty()) {
                return button == 0;
            }
            painting = true;
            strokeAdds = !excluded.contains(cell.get());
            stroke.clear();
            stroke.add(cell.get());
            zones();
            return true;
        }

        @Override
        public void up(int button) {
            if (button != 0 || !painting) {
                return;
            }
            painting = false;
            var cells = Set.copyOf(stroke);
            stroke.clear();
            boolean adds = strokeAdds;
            change(() -> {
                if (adds) {
                    excluded.addAll(cells);
                } else {
                    excluded.removeAll(cells);
                }
            });
        }
    }

    private Optional<DistrictPlan.Cell> cellUnderPointer() {
        var hover = scene.getLastHoverPosFace();
        BlockPos at = hover != null ? hover.pos() : scene.groundUnderPointer().orElse(null);
        if (at == null || at.getX() < 0 || at.getZ() < 0 || at.getX() >= width || at.getZ() >= depth) {
            return Optional.empty();
        }
        return Optional.of(new DistrictPlan.Cell(at.getX(), at.getZ()));
    }

    private void tick() {
        hierarchy.tick();
        if (holding) {
            aim();
        }
        if (painting) {
            cellUnderPointer().ifPresent(cell -> {
                if (stroke.add(cell)) {
                    zones();
                }
            });
        }
        tip();
    }

    // What the pointer is over: the part a block belongs to, a lot, or what a click would do.
    private void tip() {
        Object now;
        Component tip;
        var hover = scene.getLastHoverPosFace();
        if (brush) {
            now = "brush";
            tip = text("brush.tip");
        } else if (holding) {
            now = "holding";
            tip = text("held.tip");
        } else if (district != null && hover != null) {
            var view = lots.stream().filter(each -> inside(each.rect(), hover.pos().getX(), hover.pos().getZ()))
                .findFirst();
            now = view.map(DesignPreview.LotView::key).orElse(null);
            tip = view.map(this::lotLine).orElse(Component.empty());
        } else if (hover != null && sources.containsKey(hover.pos())) {
            var part = sources.get(hover.pos());
            now = part;
            tip = part.path().isEmpty() ? Component.empty() : Component.literal(part.path()
                + (part.role().isEmpty() ? "" : "  · " + part.role()));
        } else {
            now = null;
            tip = Component.empty();
        }
        if (!java.util.Objects.equals(now, said)) {
            said = now;
            ShipScene.tip(scene, tip);
        }
    }

    private Component lotLine(DesignPreview.LotView view) {
        Component role = roleName(view.role());
        return view.pick().<Component>map(pick -> Component.translatable(KEY + "lot.line", role,
                templateName(pick.template())))
            .orElse(role);
    }

    private Component roleName(String role) {
        if (district == null || role.isEmpty()) {
            return text("lot.street");
        }
        return district.face().word(client.options.languageCode, role).<Component>map(Component::literal)
            .orElseGet(() -> Component.translatableWithFallback(KEY + "sample.role." + role, role));
    }

    private Component templateName(ResourceLocation template) {
        Pattern found = templates.get(template);
        return found == null ? Component.literal(template.getPath())
            : word(found.face(), Face.TITLE, Component.literal(template.getPath()));
    }

    // --------------------------------------------------------------------------------------- the inspector

    private void panel() {
        catalogue.highlight();
        tools.clearAllChildren();
        if (district != null) {
            inspector.title(word(face, Face.TITLE, Component.literal(id.getPath())));
            districtPanel();
            return;
        }
        if (!active()) {
            inspector.title(text("inspector"));
            tools.addChildren(Rows.note(text(parts.isEmpty() ? "inspector.empty" : "inspector.none")));
            return;
        }
        var title = scripts.containsKey(id) ? text("new") : Component.literal(id.getPath());
        inspector.title(word(face, Face.TITLE, title));
        if (holding) {
            tools.addChildren(Rows.note(text("held.note")));
        }
        if (blueprint == null && !writable()) {
            tools.addChildren(Rows.note(text("readonly")));
        }
        geometry();
        Draft.Source selection = Draft.Source.NONE;
        var ordered = schema.settings().stream().sorted(java.util.Comparator.comparing(setting ->
            !selection.labels().contains(setting.key()) && !selection.role().equals(setting.key()))).toList();
        if (!ordered.isEmpty()) {
            tools.addChildren(EditorRail.section(text("settings")));
        }
        for (Schema.Setting setting : ordered) {
            var row = Rows.row();
            row.layout(l -> l.height(18));
            var control = DistrictKnobs.control(setting, face, values, this::retuned, opened -> { });
            Tokens.name(control, KEY + "knob." + setting.key());
            row.addChildren(Rows.name(word(face, setting.key(), setting.name())), control);
            tools.addChildren(row);
        }
        if (blueprint == null) {
            Button script = action("source", this::editSource);
            if (!writable()) {
                script.setText(text("fork"));
            }
            tools.addChildren(Rows.actions(script));
        }
    }

    // A knob's control has already changed the values; the state before it is the one last laid.
    private void retuned() {
        if (settled != null && settled.call() != null && settled.call().knobs().equals(values.save(schema))) {
            return;
        }
        if (settled != null && settled.call() != null) {
            rewriteKnobs(settled);
        }
    }

    private void districtPanel() {
        tools.addChildren(EditorRail.section(text("area.title")));
        number(text("width"), width, 8, 256, n -> width = n);
        number(text("depth"), depth, 8, 256, n -> depth = n);
        Button paint = action("brush", () -> {
            brush(!brush);
            panel();
        });
        paint.setText(text(brush ? "brush.stop" : "brush"));
        if (brush) {
            paint.addClass("folkways_selected");
        }
        paint.style(s -> s.tooltips(text("brush.tip")));
        tools.addChildren(Rows.actions(paint, action("reset", () -> change(excluded::clear))));

        tools.addChildren(EditorRail.section(text("variation")));
        var seedRow = Rows.row();
        seedRow.layout(l -> l.height(18));
        TextField typed = new TextField();
        typed.setValue(Long.toString(seed), false);
        typed.setTextRegexValidator("-?\\d{0,19}");
        typed.layout(l -> l.flexGrow(1).flexShrink(1).height(14));
        Tokens.name(typed, KEY + "seed");
        typed.setTextResponder(value -> {
            try {
                long next = Long.parseLong(value);
                if (next != seed) {
                    State before = state();
                    seed = next;
                    record(before);
                    redraw();
                }
            } catch (NumberFormatException ignored) {
                // Still being typed.
            }
        });
        seedRow.addChildren(Rows.name(text("seed")), typed);
        tools.addChildren(seedRow);
        lot.flatMap(this::lotView).ifPresentOrElse(this::lotPanel,
            () -> tools.addChildren(Rows.note(text("lot.hint"))));

        if (!schema.settings().isEmpty()) {
            tools.addChildren(EditorRail.section(text("settings")));
        }
        for (Schema.Setting setting : schema.settings()) {
            var row = Rows.row();
            row.layout(l -> l.height(18));
            var control = DistrictKnobs.control(setting, face, values, this::retuned, opened -> { });
            Tokens.name(control, KEY + "knob." + setting.key());
            row.addChildren(Rows.name(word(face, setting.key(), setting.name())), control);
            tools.addChildren(row);
        }
        DistrictSamples.controls(tools, district, templates, samples, next -> change(() -> samples = next));
        tools.addChildren(Rows.actions(action("source", this::editSource)));
    }

    private void lotPanel(DesignPreview.LotView view) {
        tools.addChildren(EditorRail.section(text("lot")));
        tools.addChildren(Rows.text(lotLine(view)));
        tools.addChildren(Rows.note(text("lot.size", view.rect().width(), view.rect().depth())));
        if (view.pick().isEmpty()) {
            return;
        }
        Button lock = action("lot.lock", () -> change(() -> samples = view.locked()
            ? samples.unlock(view.key()) : samples.lock(view.key(), view.pick().get())));
        lock.setText(text(view.locked() ? "lot.unlock" : "lot.lock"));
        if (view.locked()) {
            lock.addClass("folkways_selected");
        }
        Button swap = action("lot.swap", () -> change(() -> samples = samples.unlock(view.key()).swap(view.key())));
        swap.style(s -> s.tooltips(text("lot.swap.tip")));
        tools.addChildren(Rows.actions(lock, swap));
    }

    private void fillMaterials() {
        materialList.clearAllChildren();
        if (combined == null) {
            materialList.addChildren(Rows.note(text("empty")));
            return;
        }
        var counts = new LinkedHashMap<Block, Integer>();
        combined.cells().stream().filter(cell -> !cell.state().isAir())
            .forEach(cell -> counts.merge(cell.state().getBlock(), 1, Integer::sum));
        counts.entrySet().stream().sorted(Map.Entry.<Block, Integer>comparingByValue().reversed()).forEach(entry -> {
            var row = Rows.row();
            row.addChildren(Rows.icon(new ItemStack(entry.getKey())), Rows.name(entry.getKey().getName()),
                Rows.value(Component.literal("× " + entry.getValue())));
            materialList.addChildren(row);
        });
    }

    private void geometry() {
        tools.addChildren(EditorRail.section(text("geometry")));
        if (pattern != null && pattern.accepts().containsAll(Set.of(Hint.ZONE, Hint.PATH))) {
            tools.addChildren(action(path ? "zone" : "path", () -> change(() -> path = !path)));
        }
        if (blueprint != null) {
            tools.addChildren(Rows.actions(action("rotate", () -> transform(Rotation.CLOCKWISE_90, Mirror.NONE)),
                action("mirror", () -> transform(Rotation.NONE, Mirror.LEFT_RIGHT))));
        } else if (path) {
            tools.addChildren(Rows.actions(button(Component.literal("‹"), () -> {
                point = Math.floorMod(point - 1, points.size());
                display();
                panel();
            }), Rows.value(text("point", point + 1, points.size())),
                button(Component.literal("›"), () -> {
                    point = (point + 1) % points.size();
                    display();
                    panel();
                })));
            BlockPos at = points.get(point);
            tools.addChildren(Rows.note(Component.literal(at.toShortString())));
            tools.addChildren(Rows.actions(action("insert", () -> {
                if (points.size() < Hint.MOST_POINTS) {
                    change(() -> points.add(++point, at.south(4)));
                }
            }), action("delete", () -> {
                if (points.size() > 2) {
                    change(() -> {
                        points.remove(point);
                        point = Math.clamp(point, 0, points.size() - 1);
                    });
                }
            })));
        } else {
            number(text("width"), width, 1, 128, n -> width = n);
            number(text("depth"), depth, 1, 128, n -> depth = n);
            number(text("height"), height, 1, 128, n -> height = n);
            tools.addChildren(Rows.actions(action("rotate", this::turn)));
        }
    }

    private void number(Component label, int value, int min, int max, IntConsumer set) {
        var row = Rows.row();
        row.layout(l -> l.height(18));
        Label shown = Rows.value(Component.literal("" + value));
        shown.layout(l -> l.width(22).flexShrink(0));
        shown.textStyle(s -> s.textAlignHorizontal(com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal.CENTER));
        row.addChildren(Rows.name(label), step(-1, value, min, max, set), shown, step(1, value, min, max, set));
        tools.addChildren(row);
    }

    private Button step(int by, int value, int min, int max, IntConsumer set) {
        var button = button(Component.literal(by < 0 ? "−" : "+"), () -> change(() ->
            set.accept(Math.clamp(value + by * (Screen.hasShiftDown() ? 8 : 1), min, max))));
        button.layout(l -> l.width(14).height(14).flexShrink(0).paddingAll(0));
        return button;
    }

    private void transform(Rotation rotation, Mirror mirror) {
        blueprint.transformed(rotation, mirror).ifPresentOrElse(next -> change(() -> blueprint = next),
            () -> chrome.toast(text("unsupported"), EditorChrome.Tone.BAD));
    }

    // --------------------------------------------------------------------------------------- the script

    private boolean pendingProgram() {
        if (!program.dirty()) {
            return false;
        }
        program.open();
        chrome.toast(text("program.pending"), EditorChrome.Tone.BAD);
        return true;
    }

    private boolean pendingSource() {
        if (active() && blueprint == null && !source().equals(compiled)) {
            chrome.toast(text("validate"), EditorChrome.Tone.BAD);
            return true;
        }
        return false;
    }

    private void replaceSource(String next) {
        if (pendingProgram() || pendingSource() || pattern == null || current == null) {
            return;
        }
        State before = state();
        try {
            BlockPos corner = result.corner();
            compile(id, false, next, before.call().knobs());
            record(before);
            redraw(corner);
            panel();
        } catch (RuntimeException error) {
            failure(error);
        }
    }

    private void rewriteKnobs(State before) {
        if (before.call() == null || !before.call().id().equals(id)) {
            chrome.toast(text("stale"), EditorChrome.Tone.BAD);
            return;
        }
        if (pendingProgram() || pendingSource()) {
            values = KnobValues.restore(schema, before.call().knobs());
            panel();
            return;
        }
        try {
            writeDefaults(before.call().knobs());
            record(before);
            redraw();
            panel();
        } catch (RuntimeException error) {
            restore(before);
            panel();
            failure(error);
        }
    }

    private void writeDefaults(CompoundTag before) {
        CompoundTag after = values.save(schema);
        String next = KnobEdits.apply(compiled, schema, before, after);
        Schema updated = district == null ? library.pattern(id, next).knobs() : library.district(id, next).knobs();
        CompoundTag defaults = KnobValues.of(updated).save(updated);
        for (var setting : schema.settings()) {
            String key = setting.key();
            if (!java.util.Objects.equals(before.get(key), after.get(key))
                    && !java.util.Objects.equals(defaults.get(key), after.get(key))) {
                throw new KnobEdits.Refused(key);
            }
        }
        compile(id, district != null, next, after);
    }

    private String programSource() {
        if (district != null) {
            return "";
        }
        var calls = new ArrayList<>(parts.stream().map(Placed::call).toList());
        if (active() && !holding) {
            calls.add(selected, call());
        }
        if (calls.size() == 1) {
            var only = calls.getFirst();
            if (customPrograms.contains(only.id()) && only.origin().equals(BlockPos.ZERO)
                    && only.facing() == Direction.NORTH && only.size().equals(new Vec3i(24, 16, 24))
                    && only.path().isEmpty()) {
                return only.source();
            }
        }
        return calls.isEmpty() ? "" : DesignSource.write(calls, route);
    }

    private void refreshProgram() {
        try {
            program.replace(programSource());
        } catch (RuntimeException error) {
            program.replace("");
            failure(error);
        }
    }

    private void showProgram() {
        if (district != null) {
            editSource();
            return;
        }
        if (!program.dirty()) {
            refreshProgram();
        }
        program.open();
    }

    private void saveProgram(String text) {
        if (pendingProgram() || pendingSource()) {
            return;
        }
        if (combined == null || text.isBlank() || holding || active() && current == null) {
            chrome.toast(text("validate"), EditorChrome.Tone.BAD);
            return;
        }
        try {
            if (!text.equals(programSource())) {
                chrome.toast(text("stale"), EditorChrome.Tone.BAD);
                return;
            }
            runProgram(text, true);
        } catch (RuntimeException error) {
            failure(error);
        }
    }

    private void previewProgram(String text) {
        if (pendingSource()) {
            return;
        }
        if (holding || district != null || active() && current == null) {
            chrome.toast(text("program.finish"), EditorChrome.Tone.BAD);
            return;
        }
        runProgram(text, false);
    }

    private void runProgram(String text, boolean save) {
        ResourceLocation key = ResourceLocation.fromNamespaceAndPath("local", "design");
        String filename = name.getValue();
        try {
            var pattern = library.pattern(key, text);
            var hint = new Hint.Zone(BlockPos.ZERO, new BlockPos(23, 15, 23));
            var site = new Commission(hint, Chosen.defaults(pattern.knobs()), DesignPreview.FLOOR,
                Direction.NORTH, Patterns.seedOf(pattern, hint));
            int ticket = ++request;
            State before = state();
            chrome.busy(true);
            Drafting.draw(pattern, site).whenCompleteAsync((drawing, error) -> {
                if (ticket != request || !(client.screen instanceof EditorSpace space && space.scene == scene)) {
                    return;
                }
                chrome.busy(false);
                if (!before.equals(state()) || !text.equals(program.text()) || pendingSource()) {
                    chrome.toast(text("stale"), EditorChrome.Tone.BAD);
                    return;
                }
                if (error != null) {
                    failure(error);
                } else if (drawing instanceof Drawn.Refused refused) {
                    chrome.toast(refused.component(), EditorChrome.Tone.BAD);
                } else if (drawing instanceof Drawn.Ready ready) {
                    try {
                        if (!ready.missing().isEmpty() || !ready.draft().unloaded().isEmpty()) {
                            chrome.toast(text("error", ready.missing().toString()), EditorChrome.Tone.BAD);
                            return;
                        }
                        if (save) {
                            if (combined == null || !DesignPreview.sameDrawing(combined, ready.draft())) {
                                chrome.toast(text("program.mismatch"), EditorChrome.Tone.BAD);
                                return;
                            }
                            writeScript(filename, text, true);
                            return;
                        }
                        var parsed = DesignSource.parse(text);
                        if (parsed.isPresent()) {
                            unpack(parsed.get(), ready);
                        } else {
                            // Hand-written logic belongs to a single editable rule. Never regenerate it from cells.
                            parts.clear();
                            clearCurrent();
                            startDraft(false, text, new CompoundTag());
                            customPrograms.add(id);
                            defaults();
                            selected = 0;
                            origin = BlockPos.ZERO;
                            route = true;
                        }
                        program.replace(text);
                        record(before);
                        redraw();
                        panel();
                    } catch (IOException | RuntimeException failed) {
                        failure(failed);
                    }
                }
            }, client);
        } catch (RuntimeException error) {
            failure(error);
        }
    }

    private void unpack(DesignSource.Composition composition, Drawn.Ready ready) {
        if (composition.parts().isEmpty() || ready.placed().size() != composition.parts().size()) {
            throw new IllegalArgumentException(text("program.mismatch").getString());
        }
        List<Placed> standing = new ArrayList<>();
        for (int i = 0; i < composition.parts().size(); i++) {
            standing.add(new Placed(ready.placed().get(i), composition.parts().get(i)));
        }
        int index = Math.min(selected, standing.size() - 1);
        restore(standing.remove(index).call(), false);
        selected = index;
        parts.clear();
        parts.addAll(standing);
        route = composition.route();
    }

    private void editSource() {
        if (pendingProgram() || !active() || blueprint != null) {
            return;
        }
        if (!writable()) {
            State before = state();
            try {
                boolean standalone = parts.isEmpty() && !holding && id.equals(drawing.rule);
                startDraft(district != null, copySource(), values.save(schema));
                if (standalone) {
                    beginDrawing();
                }
            } catch (RuntimeException error) {
                failure(error);
                return;
            }
            record(before);
            redraw();
            panel();
        }
        source.title(text("source.of", word(face, Face.TITLE, Component.literal(id.getPath()))));
        source.open();
    }

    private void save() {
        if (pendingProgram() || pendingSource()) {
            return;
        }
        if (district != null) {
            saveSource();
            return;
        }
        if (combined == null || holding || active() && current == null) {
            chrome.toast(text(holding ? "program.finish" : "empty"), EditorChrome.Tone.BAD);
            return;
        }
        // Keep a standalone pattern's parameters, imports and draw function intact. An assembly or a
        // transformed instance needs the placement calls in draw(site) to reproduce its geometry.
        try {
            Instance only = active() && parts.isEmpty() ? call()
                : !active() && parts.size() == 1 ? parts.getFirst().call() : null;
            if (only != null && only.id().equals(drawing.rule) && only.blueprint() == null
                    && only.origin().equals(BlockPos.ZERO) && only.facing() == Direction.NORTH
                    && only.size().equals(drawing.size) && only.path().equals(drawing.path)) {
                String body = only.source() != null ? only.source() : library.sources().get(only.id());
                saveRule(body, true);
            } else {
                String source = programSource();
                program.replace(source);
                saveProgram(source);
            }
        } catch (IOException | RuntimeException error) {
            failure(error);
        }
    }

    private void exportBlueprint() {
        if (pendingProgram() || pendingSource() || holding || district != null) {
            return;
        }
        if (combined == null) {
            chrome.toast(text("empty"), EditorChrome.Tone.BAD);
            return;
        }
        try {
            var file = DraftTemplate.of(combined, SharedConstants.getCurrentVersion().getDataVersion().getVersion());
            chrome.toast(text("saved", DesignLibrary.save(name.getValue(), file).getFileName().toString()),
                EditorChrome.Tone.GOOD);
        } catch (IOException | RuntimeException error) {
            failure(error);
        }
    }

    private String source() {
        return String.join("\n", code.getValue());
    }

    private String copySource() {
        String copy = compiled;
        if (district != null && !district.patternNamespace().equals("local")
                && !compiled.matches("(?s).*\\bpattern_namespace\\s*=.*")) {
            copy += "\npattern_namespace = \"" + district.patternNamespace() + "\"\n";
        }
        return copy;
    }

    private void saveSource() {
        if (pendingProgram() || !active() || blueprint != null) {
            return;
        }
        if (!source().equals(compiled)) {
            chrome.toast(text("validate"), EditorChrome.Tone.BAD);
            return;
        }
        try {
            saveRule(copySource(), district != null || parts.isEmpty() && !holding
                && (drawing.file == null || id.equals(drawing.rule)));
        } catch (IOException | RuntimeException error) {
            failure(error);
        }
    }

    private void saveRule(String text, boolean whole) throws IOException {
        Document saved = writeScript(name.getValue(), text, whole);
        if (whole && active() && !saved.id().equals(id)) {
            // The first save (or Save As) makes a real local rule the current selection.
            compile(saved.id(), saved.district(), text, values.save(schema));
            drawing.rule = id;
            redraw();
            panel();
        }
    }

    private Document writeScript(String filename, String text, boolean whole) throws IOException {
        boolean region = district != null;
        Document original = whole ? drawing.file : document(id, region).orElse(null);
        Document saved = DesignLibrary.save(filename, region, text, original);
        ResourceLocation key = saved.id();
        boolean fresh = document(key, region).isEmpty();
        (region ? savedDistricts : savedPatterns).put(key, saved);
        if (fresh) {
            Component label = Component.literal(saved.name());
            if (region) {
                addDistrict(key, label);
            } else {
                addPattern(key, new ItemStack(Items.WRITABLE_BOOK), label);
            }
        }
        if (whole) {
            drawing.file = saved;
        }
        chrome.toast(text("saved", saved.name() + ".star"), EditorChrome.Tone.GOOD);
        return saved;
    }

    private void failure(Throwable error) {
        chrome.busy(false);
        if (error instanceof KnobEdits.Refused refused) {
            chrome.toast(refused.component(), EditorChrome.Tone.BAD);
            return;
        }
        var message = error.getMessage();
        chrome.toast(text("error", message == null ? error.getClass().getSimpleName() : message),
            EditorChrome.Tone.BAD);
    }

    private void apply(JsonObject suggestion) {
        if (pendingProgram() || !active() || blueprint != null) {
            return;
        }
        State before = state();
        Script buffer = scripts.get(id);
        try {
            String text = source();
            if (suggestion != null) {
                if (!DesignAssistant.matches(suggestion, revision)) {
                    chrome.toast(text("stale"), EditorChrome.Tone.BAD);
                    return;
                }
                if (suggestion.has("source")) {
                    text = suggestion.get("source").getAsString();
                }
            }
            JsonObject changes = suggestion != null && suggestion.has("knobs")
                ? suggestion.getAsJsonObject("knobs") : new JsonObject();
            compile(id, district != null, text, new CompoundTag());
            if (!changes.isEmpty()) {
                State basis = state();
                DesignAssistant.adjust(schema, values, changes);
                writeDefaults(basis.call().knobs());
            }
            if (pattern != null && !pattern.accepts().contains(path ? Hint.PATH : Hint.ZONE)) {
                path = !path;
            }
            record(before);
            chrome.settled();
            redraw();
            panel();
        } catch (RuntimeException error) {
            restore(before);
            if (buffer != null) {
                scripts.put(id, buffer);
                code.setValue(buffer.buffer().split("\\R", -1), false);
            }
            failure(error);
        }
    }

    private void chat(DesignAssistant talk) {
        chat.body().clearAllChildren();
        var box = Rows.fills(Rows.box());
        var answer = Rows.text(Component.empty());
        box.addScrollViewChild(answer);
        var prompt = new TextField();
        var send = action("send", () -> {
            if (talk.running() || prompt.getValue().isBlank()) {
                return;
            }
            JsonObject snapshot = new JsonObject();
            revision = UUID.randomUUID().toString();
            snapshot.addProperty("revision", revision);
            snapshot.addProperty("id", id.toString());
            snapshot.addProperty("kind", district == null ? "pattern" : "district");
            snapshot.addProperty("source", source());
            JsonObject knobs = new JsonObject();
            for (var setting : schema.settings()) {
                String key = setting.key();
                switch (setting) {
                    case Schema.Setting.Flag flag -> knobs.addProperty(key, values.flag(key));
                    case Schema.Setting.Count count -> knobs.addProperty(key, values.count(key));
                    case Schema.Setting.Choice choice -> knobs.addProperty(key, values.choice(key).toString());
                    case Schema.Setting.Items items -> knobs.addProperty(key, values.filtersOf(key).toString());
                }
            }
            snapshot.add("knobs", knobs);
            snapshot.addProperty("width", width);
            snapshot.addProperty("depth", depth);
            snapshot.addProperty("height", height);
            if (path) {
                snapshot.addProperty("path", points.toString());
            }
            snapshot.addProperty("diagnostic", chrome.summary().getString());
            if (snapshot.toString().length() > 192 * 1024) {
                chrome.toast(text("too_large"), EditorChrome.Tone.BAD);
                return;
            }
            talk.ask(prompt.getValue(), snapshot);
            prompt.setValue("", false);
        });
        var accept = action("accept", () -> talk.proposal().ifPresent(this::apply));
        var stop = action("stop", talk::stop);
        box.addEventListener(UIEvents.TICK, event -> {
            var entries = talk.entries();
            if (!entries.isEmpty()) {
                answer.setText(entries.getLast());
            }
            send.setDisplay(!talk.running());
            stop.setDisplay(talk.running());
            accept.setActive(!talk.running() && revision != null
                && talk.proposal().filter(edit -> DesignAssistant.matches(edit, revision)).isPresent());
        });
        chat.body().addChildren(Rows.note(text("share")), box, prompt, Rows.actions(send, stop, accept));
        chat.open();
    }

    // ----------------------------------------------------------------------------------------------- the keys

    private final class Keys implements EditorSpace.Keys {
        @Override
        public void fit() {
            BuildingEditor.this.fit();
        }

        @Override
        public void undo() {
            BuildingEditor.this.undo();
        }

        @Override
        public boolean holding() {
            return holding;
        }

        @Override
        public boolean pressed(int keyCode, int modifiers) {
            switch (keyCode) {
                case InputConstants.KEY_ESCAPE -> {
                    if (holding) {
                        cancelHeld();
                        return true;
                    }
                    if (brush) {
                        brush(false);
                        panel();
                        return true;
                    }
                    if (district != null ? lot.isPresent() : current != null) {
                        deselect();
                        return true;
                    }
                    return false;
                }
                case InputConstants.KEY_R -> {
                    turn();
                    return true;
                }
                case InputConstants.KEY_D -> {
                    if (Screen.hasControlDown()) {
                        duplicate();
                        return true;
                    }
                    return false;
                }
                case InputConstants.KEY_B -> {
                    if (district != null) {
                        brush(!brush);
                        panel();
                    }
                    return district != null;
                }
                case InputConstants.KEY_DELETE, InputConstants.KEY_BACKSPACE -> {
                    delete();
                    return true;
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
}

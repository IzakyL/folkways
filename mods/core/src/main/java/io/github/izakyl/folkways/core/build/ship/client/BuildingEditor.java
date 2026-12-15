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
import com.lowdragmc.lowdraglib2.gui.ui.elements.codeeditor.language.LanguageDefinition;
import com.lowdragmc.lowdraglib2.gui.ui.elements.codeeditor.language.TokenType;
import com.lowdragmc.lowdraglib2.gui.ui.elements.codeeditor.language.TokenTypes;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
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
import io.github.izakyl.folkways.core.build.draft.client.KnobValues;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.DeskTextures;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

/** A scratch world. Only the local Save buttons write files. */
final class BuildingEditor {
    private static final String KEY = "folkways.design.";
    private final Minecraft client = Minecraft.getInstance();
    private final ShipScene scene = new ShipScene(false);
    private final DesignLibrary library = DesignLibrary.read();
    private final DesignCatalogue catalogue = new DesignCatalogue();
    private final UIElement tools = Rows.page();
    private final UIElement side = plate();
    private final Label status = Rows.text(Component.empty());
    private final TextField name = new TextField();
    private final CodeEditor code = new CodeEditor();
    private final Optional<DesignAssistant> assistant = DesignAssistant.Panel.open();
    private final ArrayDeque<State> undo = new ArrayDeque<>();
    private final Map<BlockPos, Draft.Source> sources = new HashMap<>();
    private final Set<DistrictPlan.Cell> excluded = new HashSet<>();
    private final Map<ResourceLocation, Pattern> templates = library.patterns().stream()
        .collect(java.util.stream.Collectors.toUnmodifiableMap(Pattern::id, pattern -> pattern));
    private Samples samples = Samples.DEFAULT;
    private final List<Part> parts = new ArrayList<>();
    private final List<BlockPos> points = new ArrayList<>();
    private final UIElement drafts = Rows.page();
    private final Map<ResourceLocation, Script> scripts = new HashMap<>();

    private record Script(boolean region, String valid, String buffer) {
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
    private List<RoomPort> ports = List.of();
    private Draft current;
    private Draft combined;
    private BlockPos picked;
    private int request;
    private String revision;
    private String compiled;
    private boolean editing;
    private boolean path;
    private int point;
    private State previous;

    private record State(CompoundTag knobs, int width, int depth, int height, BlockPos origin,
            List<BlockPos> points, boolean path, Set<DistrictPlan.Cell> excluded, Blueprint blueprint,
            List<Part> parts, String source, Samples samples) {
    }

    static void open(List<BlueprintsPage.Entry> entries) {
        var editor = new BuildingEditor();
        var mc = editor.client;
        var ui = new ModularUI(UI.of(editor.build(entries), List.of(
            StylesheetManager.INSTANCE.getStylesheetSafe(StylesheetManager.MC),
            StylesheetManager.INSTANCE.getStylesheetSafe(
                ResourceLocation.fromNamespaceAndPath("folkways_core", "lss/desk.lss"))),
            screen -> screen), mc.player);
        mc.setScreen(new EditorSpace(ui, text("title"), mc.screen, editor.scene, editor::fit, editor::undo));
    }

    private static Component text(String key, Object... args) {
        return Component.translatable(KEY + key, args);
    }

    private static UIElement plate() {
        return new UIElement().layout(l -> l.positionType(TaffyPosition.ABSOLUTE).top(5).bottom(5)
            .paddingAll(4).gapAll(3).minHeight(0)).style(s -> s.background(new ColorRectTexture(Inks.PLATE)));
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
        Tokens.name(scene, KEY + "scene");
        Tokens.name(status, KEY + "status");
        var left = plate().layout(l -> l.left(5).width(116));
        var box = Rows.fills(Rows.box());
        var list = Rows.page().layout(l -> l.gapAll(1));
        list.addChildren(drafts);
        for (var entry : entries) {
            if (entry.file() != null) {
                catalogue.add(text("blueprints"), entry.id(), new ItemStack(Items.PAPER), entry.name(),
                    () -> load(entry), () -> blueprint != null && entry.id().equals(id));
            }
        }
        library.districts().keySet().stream().sorted().forEach(key -> {
            Component label = Component.translatableWithFallback("folkways.district.kind." + Tokens.of(key), key.getPath());
            Button pick = catalogue.add(text("districts"), key, new ItemStack(Items.MAP), label,
                () -> load(key, true), () -> district != null && key.equals(id));
            Tokens.name(pick, KEY + "district." + Tokens.of(key));
        });
        for (Pattern item : library.patterns()) {
            var key = item.id();
            ItemStack icon = key.getPath().startsWith("ship_") ? ShipLook.icon(key)
                : new ItemStack(item.accepts().contains(Hint.PATH) ? Items.RAIL : Items.BRICKS);
            Button pick = catalogue.add(category(key), key, icon,
                word(item.face(), Face.TITLE, Component.literal(key.getPath())), () -> load(key, false),
                () -> district == null && blueprint == null && key.equals(id));
            Tokens.name(pick, KEY + "pattern." + Tokens.of(key));
        }
        TextField search = catalogue.populate(list);
        box.addScrollViewChild(list);
        left.addChildren(EditorRail.title(text("title")), action("new", this::create), search, box,
            Rows.actions(action("fit", this::fit), action("undo", this::undo)));
        side.layout(l -> l.right(5).width(146));
        name.textFieldStyle(s -> s.placeholder(text("name")));
        Tokens.name(name, KEY + "name");
        Tokens.name(code, KEY + "code");
        code.setLanguage(new LanguageDefinition("Starlark", List.of(
            TokenTypes.KEYWORD.createTokenType(List.of("def", "return", "for", "in", "if", "else", "elif",
                "and", "or", "not", "break", "continue", "pass", "load", "True", "False", "None")),
            TokenTypes.STRING, new TokenType(TokenTypes.COMMENT.name).setPattern("#.*"), TokenTypes.NUMBER,
            TokenTypes.IDENTIFIER, TokenTypes.OPERATOR, TokenTypes.WHITESPACE, TokenTypes.OTHER),
            Set.of(":", "(", "[", "{")).compileTokenPattern());
        code.layout(l -> l.widthPercent(100).flexGrow(1).minHeight(0));
        code.setLinesResponder(lines -> {
            Script draft = scripts.get(id);
            if (draft != null) {
                scripts.put(id, new Script(draft.region(), compiled, String.join("\n", lines)));
                revision = null;
            }
        });
        side.addChildren(Rows.note(text("help")), status);
        root.addChildren(scene, left, side, scene.wiring.controls);
        return root;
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

    private void create() {
        String source = """
            knobs = [count("height", 1, 32, default = 5)]

            def handles(site):
                return {"height": point(0, site.count("height"), 0)}

            def draw(site):
                return [blocks("pillar", {point(0, y, 0): "minecraft:stone_bricks"
                    for y in range(site.count("height"))})]
            """;
        startDraft(false, source, new CompoundTag());
        reset();
    }

    private void startDraft(boolean region, String source, CompoundTag saved) {
        ResourceLocation key = ResourceLocation.fromNamespaceAndPath("local", "draft_" + UUID.randomUUID());
        compile(key, region, source, saved, new JsonObject());
        scripts.put(key, new Script(region, source, source));
        int number = scripts.size();
        Button pick = button(text("draft", number), () -> openDraft(key));
        Tokens.name(pick, KEY + "draft." + number);
        drafts.addChildren(pick);
    }

    private void openDraft(ResourceLocation key) {
        Script draft = scripts.get(key);
        compile(key, draft.region(), draft.valid());
        reset();
        scripts.put(key, draft);
        code.setValue(draft.buffer().split("\\R", -1), false);
        editing = true;
        panel();
    }

    private void editSource() {
        if (!scripts.containsKey(id)) {
            try {
                startDraft(district != null, copySource(), values.save(schema));
            } catch (RuntimeException error) {
                failure(error);
                return;
            }
            undo.clear();
            previous = null;
            redraw();
        }
        editing = true;
        panel();
    }

    private void load(ResourceLocation key, boolean region) {
        try {
            compile(key, region, (region ? library.districts() : library.sources()).get(key));
            reset();
        } catch (RuntimeException error) {
            failure(error);
        }
    }

    private void compile(ResourceLocation key, boolean region, String source) {
        compile(key, region, source, new CompoundTag(), new JsonObject());
    }

    private void compile(ResourceLocation key, boolean region, String source, CompoundTag saved, JsonObject changes) {
        DistrictKind nextDistrict = region ? library.district(key, source) : null;
        Pattern nextPattern = region ? null : library.pattern(key, source);
        Schema nextSchema = region ? nextDistrict.knobs() : nextPattern.knobs();
        KnobValues nextValues = KnobValues.restore(nextSchema, saved);
        DesignAssistant.adjust(nextSchema, nextValues, changes);
        id = key;
        district = nextDistrict;
        pattern = nextPattern;
        blueprint = null;
        schema = nextSchema;
        values = nextValues;
        face = region ? district.face() : pattern.face();
        compiled = source;
        scripts.replace(key, new Script(region, source, source));
        code.setValue(source.split("\\R", -1), false);
    }

    private void load(BlueprintsPage.Entry entry) {
        try {
            blueprint = StructureNbt.toBlueprint(entry.file(), client.level.registryAccess(), UUID.randomUUID(),
                entry.name().getString(), 0, StructureNbt.AirMeaning.UNCONSTRAINED,
                FolkwaysConfig.maxBuildCells()).orElseThrow();
            id = entry.id();
            pattern = null;
            district = null;
            compiled = "";
            schema = Schema.none();
            face = Face.plain();
            reset();
        } catch (RuntimeException error) {
            failure(error);
        }
    }

    private void reset() {
        values = KnobValues.of(schema);
        width = depth = district == null ? 24 : 64;
        height = 16;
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
        origin = new BlockPos(parts.stream().mapToInt(p -> p.origin().getX() + p.draft().extent().size().getX())
            .max().orElse(0), 0, 0);
        editing = false;
        undo.clear();
        previous = null;
        picked = null;
        scene.picked(Optional.empty(), Optional.empty());
        scene.unframe();
        redraw();
        panel();
    }

    private State state() {
        return new State(values.save(schema), width, depth, height, origin, List.copyOf(points), path,
            Set.copyOf(excluded), blueprint, List.copyOf(parts), compiled, samples);
    }

    private void undo() {
        if (undo.isEmpty()) {
            return;
        }
        State saved = undo.pop();
        if (!saved.source().equals(compiled)) {
            compile(id, district != null, saved.source());
        }
        values = KnobValues.restore(schema, saved.knobs());
        width = saved.width();
        depth = saved.depth();
        height = saved.height();
        origin = saved.origin();
        points.clear();
        points.addAll(saved.points());
        point = points.size() - 1;
        path = saved.path();
        excluded.clear();
        excluded.addAll(saved.excluded());
        samples = saved.samples();
        blueprint = saved.blueprint();
        parts.clear();
        parts.addAll(saved.parts());
        previous = null;
        redraw();
        panel();
    }

    private void change(Runnable edit) {
        edit.run();
        redraw();
        panel();
    }

    private void redraw() {
        if (previous != null) {
            undo.push(previous);
            if (undo.size() > 40) {
                undo.removeLast();
            }
        }
        State snapshot = state();
        previous = snapshot;
        int ticket = ++request;
        revision = null;
        current = null;
        combined = null;
        sources.clear();
        status.setText(text("drawing"));
        scene.handles(Map.of());
        scene.picked(Optional.empty(), Optional.empty());
        ports = List.of();
        CompletableFuture<Drawn> drawing;
        Commission site = null;
        try {
            if (pattern != null) {
                Hint hint = path ? new Hint.Path(points)
                    : new Hint.Zone(BlockPos.ZERO, new BlockPos(width - 1, height - 1, depth - 1));
                site = new Commission(hint, Chosen.of(schema, values), DesignPreview.FLOOR, Direction.NORTH,
                    Patterns.seedOf(pattern, hint));
                drawing = Drafting.draw(pattern, site);
            } else if (district != null) {
                var kind = district;
                drawing = Drafting.prepare(() -> new Drawn.Ready(BlockPos.ZERO, DesignPreview.district(kind,
                    snapshot.knobs(), snapshot.width(), snapshot.depth(), snapshot.excluded(),
                    snapshot.samples(), templates, 0L).draft()));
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
            if (error != null) {
                failure(error);
            } else if (result instanceof Drawn.Refused refused) {
                scene.wiring.update(List.of(), Map.of());
                scene.show(Map.of(), List.of(), List.of());
                status.setText(refused.component());
            } else if (result instanceof Drawn.Ready ready) {
                if (!ready.missing().isEmpty()) {
                    status.setText(text("error", ready.missing().toString()));
                    return;
                }
                try {
                    current = ready.draft();
                    if (captured != null) {
                        controls(captured, ready);
                    }
                    display();
                } catch (RuntimeException failure) {
                    current = null;
                    failure(failure);
                }
            }
        }, client);
    }

    private void controls(Commission site, Drawn.Ready ready) {
        BlockPos anchor = origin.offset(site.hint().anchor()).subtract(ready.corner());
        var size = current.extent().size();
        BoundingBox bounds = BoundingBox.fromCorners(origin, origin.offset(size).offset(-1, -1, -1));
        ports = pattern.portsAt(site).stream().map(port -> port.placed(anchor, Rotation.NONE)).toList();
        for (var port : ports) {
            if (!bounds.isInside(port.at()) || bounds.isInside(port.at().relative(port.face()))) {
                throw new IllegalArgumentException(port.id());
            }
        }
        Map<BlockPos, IntConsumer> handles = new HashMap<>();
        if (path) {
            for (int i = 0; i < points.size(); i++) {
                int index = i;
                BlockPos pos = points.get(i);
                handles.put(origin.offset(pos).subtract(ready.corner()).above(size.getY()), delta ->
                    change(() -> points.set(index, pos.above(delta))));
            }
        } else {
            handles.put(origin.offset(size.getX(), 0, size.getZ() / 2),
                delta -> change(() -> width = Math.clamp(width + delta, 1, 128)));
            handles.put(origin.offset(size.getX() / 2, 0, size.getZ()),
                delta -> change(() -> depth = Math.clamp(depth + delta, 1, 128)));
        }
        pattern.controls(site).forEach((pos, setting) -> {
            BlockPos at = anchor.offset(pos);
            if (!bounds.inflatedBy(16).isInside(at)) {
                throw new IllegalArgumentException(setting.key());
            }
            handles.put(at, delta -> change(() -> values.set(setting, values.count(setting.key()) + delta)));
        });
        scene.handles(handles);
    }

    private void display() {
        var placed = new ArrayList<Part>();
        if (district == null) {
            placed.addAll(parts);
        }
        placed.add(new Part(current, origin, ports));
        if (district == null && placed.stream().anyMatch(part -> !part.ports().isEmpty())) {
            var nets = ShipNets.connect(placed, net.neoforged.fml.ModList.get()::isLoaded);
            scene.wiring.update(nets, ShipNets.ports(placed));
            DesignPreview.wiring(nets).ifPresent(placed::add);
        } else {
            scene.wiring.update(List.of(), Map.of());
        }
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        for (Part part : placed) {
            for (var cell : part.draft().cells()) {
                if (!cell.state().isAir()) {
                    BlockPos at = cell.offset().offset(part.origin());
                    blocks.put(at, cell.state());
                    sources.put(at, cell.source());
                }
            }
        }
        scene.show(blocks, List.of(), List.of());
        try {
            combined = DesignPreview.combine(placed);
            status.setText(district == null ? text("blocks", blocks.size()) : text("area", width * depth));
        } catch (RuntimeException clash) {
            status.setText(text("overlap", clash.getMessage()));
        }
    }

    private void fit() {
        BoundingBox.encapsulatingPositions(sources.keySet()).ifPresent(scene::frame);
    }

    private void select(BlockPos at) {
        if (!sources.containsKey(at)) {
            return;
        }
        picked = at;
        scene.picked(Optional.of(BoundingBox.fromCorners(at, at)), Optional.empty());
        var source = sources.get(at);
        if (district != null && at.getY() == origin.getY() && !net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
            BlockPos local = at.subtract(origin);
            var cell = new DistrictPlan.Cell(local.getX(), local.getZ());
            if (!excluded.remove(cell)) {
                excluded.add(cell);
            }
            redraw();
            return;
        }
        status.setText(Component.literal(at.toShortString() + "  " + source.path() + "  "
            + source.role() + " " + String.join(", ", source.labels())));
        if (!editing && tools.getParent() != null) {
            panel();
        }
    }

    private void panel() {
        catalogue.highlight();
        side.clearAllChildren();
        side.layout(l -> l.width(editing ? Math.min(340, client.getWindow().getGuiScaledWidth() * 0.48f) : 146));
        var title = scripts.containsKey(id) ? text("new") : Component.literal(id.getPath());
        side.addChildren(EditorRail.title(word(face, Face.TITLE, title)));
        if (!scripts.containsKey(id)) {
            side.addChildren(Rows.note(text("readonly")));
        }
        if (editing) {
            side.addChildren(code, Rows.actions(action("preview", () -> apply(null)), action("back", () -> {
                editing = false;
                panel();
            })));
        } else {
            var box = Rows.fills(Rows.box());
            tools.clearAllChildren();
            geometry();
            if (district != null) {
                DistrictSamples.controls(tools, district, templates, samples, next -> change(() -> samples = next));
            }
            Draft.Source selection = sources.getOrDefault(picked, Draft.Source.NONE);
            var ordered = schema.settings().stream().sorted(java.util.Comparator.comparing(setting ->
                !selection.labels().contains(setting.key()) && !selection.role().equals(setting.key()))).toList();
            boolean inSelection = false;
            boolean first = true;
            for (Schema.Setting setting : ordered) {
                boolean matched = selection.labels().contains(setting.key()) || selection.role().equals(setting.key());
                if (first || inSelection != matched) {
                    tools.addChildren(EditorRail.section(text(matched ? "selection" : "settings")));
                    inSelection = matched;
                    first = false;
                }
                var row = Rows.row();
                var control = DistrictKnobs.control(setting, face, values, this::redraw, opened -> { });
                Tokens.name(control, KEY + "knob." + setting.key());
                row.addChildren(Rows.name(word(face, setting.key(), setting.name())), control);
                tools.addChildren(row);
            }
            if (blueprint == null) {
                Button source = action("source", this::editSource);
                if (!scripts.containsKey(id)) {
                    source.setText(text("fork"));
                }
                tools.addChildren(source);
            }
            if (district == null) {
                tools.addChildren(EditorRail.section(text("assembly")));
                tools.addChildren(Rows.actions(action("pin", this::pin), action("remove", () -> {
                    if (!parts.isEmpty()) {
                        change(parts::removeLast);
                    }
                })));
            }
            if (district == null) {
                tools.addChildren(action("materials", this::materials));
            }
            box.addScrollViewChild(tools);
            side.addChildren(box);
        }
        side.addChildren(status, name);
        if (editing || district != null) {
            side.addChildren(action("save_source", this::saveSource));
        } else {
            side.addChildren(action("save", this::save));
        }
        if (scripts.containsKey(id)) {
            assistant.ifPresent(chat -> side.addChildren(action("assistant", () -> chat(chat))));
        }
    }

    private void materials() {
        if (combined == null) {
            return;
        }
        var counts = new LinkedHashMap<Block, Integer>();
        combined.cells().stream().filter(cell -> !cell.state().isAir())
            .forEach(cell -> counts.merge(cell.state().getBlock(), 1, Integer::sum));
        side.clearAllChildren();
        var box = Rows.fills(Rows.box());
        counts.entrySet().stream().sorted(Map.Entry.<Block, Integer>comparingByValue().reversed()).forEach(entry -> {
            var row = Rows.row();
            row.addChildren(Rows.icon(new ItemStack(entry.getKey())), Rows.name(entry.getKey().getName()),
                Rows.value(Component.literal("× " + entry.getValue())));
            box.addScrollViewChild(row);
        });
        side.addChildren(EditorRail.title(text("materials")), box, action("back", this::panel));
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
            BlockPos at = points.get(point);
            tools.addChildren(Rows.actions(button(Component.literal("‹"), () -> {
                point = Math.floorMod(point - 1, points.size());
                panel();
            }), Rows.value(Component.literal((point + 1) + "/" + points.size())),
                button(Component.literal("›"), () -> {
                    point = (point + 1) % points.size();
                    panel();
                })));
            axes(at, pos -> points.set(point, pos));
            tools.addChildren(Rows.actions(action("insert", () -> {
                if (points.size() < Hint.MOST_POINTS) {
                    change(() -> points.add(++point, at.south(4)));
                }
            }), action("delete", () -> {
                if (points.size() > 2) {
                    change(() -> {
                        points.remove(point);
                        point = Math.min(point, points.size() - 1);
                    });
                }
            })));
        } else {
            number(text("width"), width, 1, 128, n -> width = n);
            number(text("depth"), depth, 1, 128, n -> depth = n);
            if (district == null) {
                number(text("height"), height, 1, 128, n -> height = n);
            } else {
                tools.addChildren(Rows.note(text("paint")), action("reset", () -> change(excluded::clear)));
            }
        }
        if (district == null) {
            tools.addChildren(EditorRail.section(text("position")));
            axes(origin, pos -> origin = pos);
        }
    }

    private void axes(BlockPos at, java.util.function.Consumer<BlockPos> moved) {
        number(Component.literal("X"), at.getX(), -512, 512, n -> moved.accept(new BlockPos(n, at.getY(), at.getZ())));
        number(Component.literal("Y"), at.getY(), -512, 512, n -> moved.accept(new BlockPos(at.getX(), n, at.getZ())));
        number(Component.literal("Z"), at.getZ(), -512, 512, n -> moved.accept(new BlockPos(at.getX(), at.getY(), n)));
    }

    private void number(Component label, int value, int min, int max, IntConsumer set) {
        var row = Rows.row();
        row.addChildren(Rows.name(label), step(-1, value, min, max, set), Rows.value(Component.literal("" + value)),
            step(1, value, min, max, set));
        tools.addChildren(row);
    }

    private Button step(int by, int value, int min, int max, IntConsumer set) {
        var button = button(Component.literal(by < 0 ? "−" : "+"), () -> change(() ->
            set.accept(Math.clamp(value + by * (net.minecraft.client.gui.screens.Screen.hasShiftDown() ? 8 : 1),
                min, max))));
        button.layout(l -> l.width(18).flexShrink(0));
        return button;
    }

    private void transform(Rotation rotation, Mirror mirror) {
        blueprint.transformed(rotation, mirror).ifPresentOrElse(next -> change(() -> blueprint = next),
            () -> status.setText(text("unsupported")));
    }

    private void pin() {
        if (combined == null || current == null) {
            return;
        }
        change(() -> {
            parts.add(new Part(current, origin, ports));
            origin = origin.east(current.extent().size().getX());
        });
    }

    private void save() {
        if (combined == null || district != null) {
            return;
        }
        if (blueprint == null && !source().equals(compiled)) {
            status.setText(text("validate"));
            return;
        }
        try {
            var file = DraftTemplate.of(combined, SharedConstants.getCurrentVersion().getDataVersion().getVersion());
            status.setText(text("saved", DesignLibrary.save(name.getValue(), file).getFileName().toString()));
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
        if (!source().equals(compiled)) {
            status.setText(text("validate"));
            return;
        }
        try {
            var file = DesignLibrary.save(name.getValue(), district != null, copySource());
            status.setText(text("saved", file.getFileName().toString()));
        } catch (IOException | RuntimeException error) {
            failure(error);
        }
    }

    private void failure(Throwable error) {
        var message = error.getMessage();
        status.setText(text("error", message == null ? error.getClass().getSimpleName() : message));
    }

    private void apply(JsonObject suggestion) {
        try {
            String source = source();
            CompoundTag saved = values.save(schema);
            if (suggestion != null) {
                if (!DesignAssistant.matches(suggestion, revision)) {
                    status.setText(text("stale"));
                    return;
                }
                if (suggestion.has("source")) {
                    source = suggestion.get("source").getAsString();
                }
            }
            JsonObject changes = suggestion != null && suggestion.has("knobs")
                ? suggestion.getAsJsonObject("knobs") : new JsonObject();
            compile(id, district != null, source, saved, changes);
            if (pattern != null && !pattern.accepts().contains(path ? Hint.PATH : Hint.ZONE)) {
                path = !path;
            }
            redraw();
            panel();
        } catch (RuntimeException error) {
            failure(error);
        }
    }

    private void chat(DesignAssistant chat) {
        side.clearAllChildren();
        side.layout(l -> l.width(Math.min(300, client.getWindow().getGuiScaledWidth() * 0.48f)));
        var box = Rows.fills(Rows.box());
        var answer = Rows.text(Component.empty());
        box.addScrollViewChild(answer);
        var prompt = new TextField();
        var send = action("send", () -> {
            if (chat.running() || prompt.getValue().isBlank()) {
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
            snapshot.addProperty("diagnostic", status.getText().getString());
            if (picked != null && sources.containsKey(picked)) {
                var part = sources.get(picked);
                snapshot.addProperty("selection", picked.toShortString());
                snapshot.addProperty("role", part.role());
                snapshot.addProperty("part", part.path());
                snapshot.addProperty("labels", String.join(", ", part.labels()));
            }
            if (snapshot.toString().length() > 192 * 1024) {
                status.setText(text("too_large"));
                return;
            }
            chat.ask(prompt.getValue(), snapshot);
            prompt.setValue("", false);
        });
        var accept = action("accept", () -> chat.proposal().ifPresent(this::apply));
        var stop = action("stop", chat::stop);
        box.addEventListener(UIEvents.TICK, event -> {
            var entries = chat.entries();
            if (!entries.isEmpty()) {
                answer.setText(entries.getLast());
            }
            send.setDisplay(!chat.running());
            stop.setDisplay(chat.running());
            accept.setActive(!chat.running() && revision != null
                && chat.proposal().filter(edit -> DesignAssistant.matches(edit, revision)).isPresent());
        });
        side.addChildren(Rows.heading(text("assistant")), Rows.note(text("share")), box, status, prompt,
            Rows.actions(send, stop, accept), action("back", this::panel));
    }
}

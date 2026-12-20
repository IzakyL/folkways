package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.codeeditor.CodeEditor;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.ShapeTrace;
import io.github.izakyl.folkways.core.build.draft.client.ShapeEdits;
import io.github.izakyl.folkways.core.build.draft.client.ShapeEdits.Axis;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.ui.screen.Window;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/** A view of the current derivation. A handle writes a call argument, never a preview cell. */
final class ShapeHierarchy {
    private static final int PAGE_SIZE = 64;
    private static final String KEY = "folkways.design.shape.";
    private static final Component TITLE = Component.translatable("folkways.design.hierarchy");

    private final EditorChrome chrome;
    private final CodeEditor code;
    private final Supplier<String> source;
    private final Runnable openSource;
    private final Consumer<String> replace;
    private final Runnable refresh;
    private final Supplier<Drawn.Ready> current;
    private int revision;
    private int page;
    private boolean reveal;
    private final Window window;
    private final UIElement pages = Rows.strip();
    private final ScrollerView tree = Rows.fills(Rows.box());
    private final UIElement controls = Rows.page().layout(l -> l.gapAll(2));
    private final Map<String, ShapeTrace> nodes = new HashMap<>();
    private final Map<String, List<Integer>> children = new HashMap<>();
    private final Set<String> expanded = new HashSet<>();
    private List<String> names = List.of();
    private int picked = -1;
    private IntConsumer pickPart;
    private Drawn.Ready ready;
    private String file;
    private String compiled;
    private BlockPos offset = BlockPos.ZERO;
    private BlockPos origin = BlockPos.ZERO;
    private ShapeTrace selected;
    private boolean all;
    private boolean append;
    private boolean ambiguous;
    private int cursorLine = -1;
    private int cursorColumn = -1;
    private int boundary;
    private boolean editable;
    private Optional<ShapeEdits.Cut> cut = Optional.empty();
    private String pending;

    ShapeHierarchy(EditorChrome chrome, CodeEditor code, Supplier<String> source, Runnable openSource,
            Consumer<String> replace, Runnable refresh, Supplier<Drawn.Ready> current) {
        this.chrome = chrome;
        this.code = code;
        this.source = source;
        this.openSource = openSource;
        this.replace = replace;
        this.refresh = refresh;
        this.current = current;
        float top = EditorChrome.barHeight() + 6;
        float height = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        window = Window.of("editor.design.hierarchy", TITLE, 6, top, EditorChrome.TREE_WIDTH,
            Math.min(340, height - top - 32), 178, 184).anchored();
        window.body().addChildren(pages, tree, controls);
        window.onClose(() -> {
            revision++;
            clearSelection();
            refresh.run();
        });
    }

    UIElement frame() {
        return window.frame();
    }

    void toggle() {
        if (window.isOpen()) {
            window.close();
        } else {
            window.open();
            reveal = true;
            rebuild();
        }
    }

    void parts(List<String> names, int picked, IntConsumer pickPart) {
        this.pickPart = pickPart;
        if (this.picked != picked || !this.names.equals(names)) {
            if (this.picked != picked || pending == null) {
                clearSelection();
            }
            this.names = List.copyOf(names);
            this.picked = picked;
            reveal = true;
            rebuild();
        }
    }

    void show(ResourceLocation id, Drawn.Ready drawing, BlockPos origin, String compiled, BlockPos anchor) {
        if (drawing == ready && this.origin.equals(origin) && offset.equals(origin.offset(anchor))
                && Objects.equals(compiled, this.compiled)) {
            return;
        }
        this.origin = origin;
        offset = origin.offset(anchor);
        file = Objects.toString(id, "");
        if (!Objects.equals(compiled, this.compiled) && !Objects.equals(compiled, pending)) {
            clearSelection();
        }
        pending = null;
        this.compiled = compiled;
        ready = drawing;
        nodes.clear();
        children.clear();
        ambiguous = false;
        if (ready != null) {
            for (int index = 0; index < ready.shapes().size(); index++) {
                var node = ready.shapes().get(index);
                if (node.path().isEmpty() || nodes.put(node.path(), node) != null) {
                    ambiguous = true;
                    break;
                }
                children.computeIfAbsent(node.parent(), key -> new ArrayList<>()).add(index);
            }
        }
        if (selected != null) {
            ShapeTrace next = nodes.get(selected.path());
            if (ambiguous || next == null || !selected.role().equals(next.role())
                    || selected.location().line() != next.location().line()) {
                clearSelection();
            } else {
                selected = next;
            }
        }
        expanded.retainAll(nodes.keySet());
        reveal = true;
        rebuild();
    }

    private void clearSelection() {
        selected = null;
        all = false;
        append = false;
        boundary = 0;
    }

    boolean busy() {
        return window.isOpen() && selected != null;
    }

    void refuseWhole() {
        refuse(text("whole"));
    }

    private void refuse(Component message) {
        chrome.toast(message, EditorChrome.Tone.BAD);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable(KEY + key, args);
    }

    private Button button(String key, Component title, Runnable action) {
        Button button = new Button().setText(title);
        Tokens.name(button, KEY + key);
        button.layout(l -> l.flexGrow(1).flexShrink(1).height(17).paddingAll(0));
        int ticket = revision;
        button.setOnClick(event -> {
            if (valid(ticket)) {
                action.run();
            }
        });
        return button;
    }

    // A press or a handle drag can outlive its tree, for example when a new preview arrives.
    private boolean valid(int ticket) {
        if (ticket != revision || ready != null && ready != current.get()) {
            refuse(Component.translatable("folkways.design.rewrite.stale"));
            return false;
        }
        return true;
    }

    private IntConsumer drag(IntConsumer action) {
        int ticket = revision;
        return steps -> {
            if (valid(ticket)) {
                action.accept(steps);
            }
        };
    }

    private void rebuild() {
        revision++;
        if (!window.isOpen()) {
            return;
        }
        tree.clearAllScrollViewChildren();
        controls.clearAllChildren();
        editable = false;
        cut = Optional.empty();
        rows();
        if (ambiguous || nodes.isEmpty()) {
            Component hint = text(ambiguous ? "duplicate" : "empty");
            if (names.isEmpty() && !ambiguous) {
                hint = Component.translatable(EditorChrome.KEY + "add_hint",
                    Component.translatable("folkways.design.library"));
            }
            tree.addScrollViewChild(Rows.note(hint));
            return;
        }
        if (selected == null) {
            return;
        }
        var location = selected.location();
        var up = button("up", Component.literal("↑"), () -> choose(nodes.get(selected.parent())));
        up.style(s -> s.tooltips(text("parent")));
        Button jump = button("source", Component.literal(selected.role() + "  L" + location.line()), this::jump);
        jump.style(s -> s.tooltips(Component.literal(location.toString())));
        controls.addChildren(Rows.strip().addChildren(up, jump, button("turn", Component.literal("↻"),
            () -> edit(Axis.TURN, 1))), Rows.strip().addChildren(
            button("scope", text(all ? "all" : "one"), () -> {
                all = !all;
                rebuild();
                refresh.run();
            }),
            button("mode", text(append ? "append" : "literal"), () -> {
                append = !append;
                rebuild();
                refresh.run();
            })));
        try {
            ShapeEdits.validate(compiled, file, ready.shapes(), selected, all);
            editable = true;
        } catch (ShapeEdits.Refused refused) {
            controls.addChildren(Rows.note(refused.reason()));
            return;
        }
        if (selected.scope().isPresent()) {
            var size = selected.scope().get().size();
            controls.addChildren(steps(Axis.X, "X", Axis.Y, "Y", Axis.Z, "Z"),
                steps(Axis.WIDTH, "W" + size.getX(), Axis.HEIGHT, "H" + size.getY(), Axis.DEPTH, "D" + size.getZ()));
        }
        if (!append) {
            try {
                cut = ShapeEdits.cut(compiled, file, ready.shapes(), selected, all);
                int count = cut.map(split -> split.shares().size() - 1).orElse(0);
                if (count > 0) {
                    boundary = Math.min(boundary, count - 1);
                    controls.addChildren(Rows.strip().addChildren(
                        button("boundary", text("boundary", boundary + 1, count), () -> {
                            boundary = (boundary + 1) % count;
                            rebuild();
                            refresh.run();
                        }),
                        button("split.minus", Component.literal("−"), () -> split(-1)),
                        button("split.plus", Component.literal("+"), () -> split(1))));
                }
            } catch (ShapeEdits.Refused refused) {
                controls.addChildren(Rows.note(refused.reason()));
            }
        }
    }

    private UIElement steps(Axis a, String first, Axis b, String second, Axis c, String third) {
        UIElement row = Rows.strip().layout(l -> l.gapAll(1));
        addSteps(row, a, first);
        addSteps(row, b, second);
        addSteps(row, c, third);
        return row;
    }

    private void addSteps(UIElement row, Axis axis, String label) {
        String key = axis.name().toLowerCase(Locale.ROOT);
        row.addChildren(button(key + ".minus", Component.literal("−"), () -> edit(axis, -1)),
            Rows.value(Component.literal(label)),
            button(key + ".plus", Component.literal("+"), () -> edit(axis, 1)));
    }

    private record Row(int index, int depth) {}

    private void push(ArrayDeque<Row> stack, String parent, int depth) {
        for (int index : children.getOrDefault(parent, List.of()).reversed()) {
            stack.push(new Row(index, depth));
        }
    }

    // Keep only one page of LDLib widgets, even when a pattern repeats thousands of leaves.
    private void rows() {
        var stack = new ArrayDeque<Row>();
        var visible = new ArrayList<Row>();
        int target = Math.max(0, picked);
        if (!ambiguous) {
            push(stack, "", 0);
        }
        while (!stack.isEmpty()) {
            var row = stack.pop();
            var node = ready.shapes().get(row.index());
            if (node == selected) {
                target = names.size() + visible.size();
            }
            visible.add(row);
            if (expanded.contains(node.path())) {
                push(stack, node.path(), row.depth() + 1);
            }
        }
        int total = names.size() + visible.size();
        int last = Math.max(0, total - 1) / PAGE_SIZE;
        page = Math.min(last, reveal ? target / PAGE_SIZE : page);
        pages.clearAllChildren();
        pages.setDisplay(last > 0);
        if (last > 0) {
            var previous = button("previous", Component.literal("←"), () -> turnPage(-1));
            previous.setActive(page > 0);
            var next = button("next", Component.literal("→"), () -> turnPage(1));
            next.setActive(page < last);
            pages.addChildren(previous, Rows.value(Component.literal((page + 1) + " / " + (last + 1))), next);
        }
        int start = page * PAGE_SIZE;
        for (int i = start; i < Math.min(total, start + PAGE_SIZE); i++) {
            var row = i < names.size() ? part(i) : shape(visible.get(i - names.size()));
            tree.addScrollViewChild(row);
            if ((reveal && target == i) || (!reveal && last > 0 && i == start)) {
                tree.scrollToChildDelayed(row);
            }
        }
        reveal = false;
    }

    private void turnPage(int by) {
        page += by;
        rebuild();
        refresh.run();
    }

    private UIElement part(int index) {
        var part = button("part." + index, Component.empty(), () -> {
            if (index == picked) {
                choose(null);
            } else {
                pickPart.accept(index);
            }
        });
        String name = names.get(index);
        var title = name.startsWith("draft_") ? Component.translatable("folkways.design.draft", index + 1)
            : Component.literal((index + 1) + "  " + name);
        part.setText(title);
        part.style(style -> style.tooltips(Component.literal(name)));
        part.layout(l -> l.widthPercent(100).flexShrink(0));
        if (index == picked) {
            part.addClass("folkways_chosen");
        }
        return part;
    }

    private UIElement shape(Row entry) {
        int index = entry.index();
        var node = ready.shapes().get(index);
        UIElement row = Rows.strip().layout(l -> l.height(18).flexShrink(0).gapAll(1)
            .paddingLeft(Math.min(48, entry.depth() * 8)));
        if (children.containsKey(node.path())) {
            var expand = button("expand." + index, Component.literal(expanded.contains(node.path()) ? "−" : "+"),
                () -> {
                    if (!expanded.add(node.path())) {
                        expanded.remove(node.path());
                    }
                    rebuild();
                    refresh.run();
                });
            expand.layout(l -> l.width(16).flexGrow(0));
            row.addChildren(expand);
        }
        var name = node.path().substring(node.parent().isEmpty() ? 0 : node.parent().length() + 1);
        var select = button("row." + index, Component.literal(name), () -> choose(node));
        select.style(s -> s.tooltips(Component.literal(node.path()), Component.literal(node.location().toString())));
        if (included(node)) {
            select.addClass("folkways_chosen");
        }
        return row.addChildren(select);
    }

    private boolean included(ShapeTrace node) {
        return selected == node || selected != null && all && node.location().equals(selected.location());
    }

    private void choose(ShapeTrace node) {
        choose(node, true);
    }

    private void choose(ShapeTrace node, boolean moveCursor) {
        clearSelection();
        selected = node;
        reveal = true;
        if (node != null) {
            for (ShapeTrace up = nodes.get(node.parent()); up != null; up = nodes.get(up.parent())) {
                expanded.add(up.path());
            }
            if (moveCursor && file.equals(node.location().file()) && compiled.equals(source.get())) {
                locate(node);
            }
        }
        rebuild();
        refresh.run();
    }

    void pick(BlockPos at) {
        if (!window.isOpen() || ready == null || ready != current.get()) {
            return;
        }
        if (ambiguous) {
            refuse(text("duplicate"));
            return;
        }
        BlockPos local = at.subtract(origin);
        for (var cell : ready.draft().cells()) {
            if (cell.offset().equals(local)) {
                choose(nodes.get(cell.source().path()));
                return;
            }
        }
    }

    private void jump() {
        if (!file.equals(selected.location().file())) {
            refuse(text("external", selected.location().file()));
            return;
        }
        if (!compiled.equals(source.get())) {
            refuse(text("dirty"));
            return;
        }
        ShapeTrace node = selected;
        openSource.run();
        locate(node);
    }

    private void locate(ShapeTrace node) {
        cursorLine = node.location().line() - 1;
        cursorColumn = node.location().column() - 1;
        code.setCursor(cursorLine, cursorColumn);
        code.collapseSelectionToCursor();
    }

    /** A click on a repeated call may refer to several shapes. Keep the choice in the tree explicit. */
    void tick() {
        if (!window.isOpen() || ready == null || ready != current.get() || ambiguous || !code.isFocused()
                || cursorLine == code.getCursorLine() && cursorColumn == code.getCursorCol()) {
            return;
        }
        cursorLine = code.getCursorLine();
        cursorColumn = code.getCursorCol();
        if (!compiled.equals(source.get())) {
            return;
        }
        var matches = ready.shapes().stream().filter(node -> file.equals(node.location().file())
            && node.location().line() == cursorLine + 1).toList();
        if (matches.size() > 1) {
            var exact = matches.stream().filter(node -> node.location().column() == cursorColumn + 1).toList();
            if (exact.size() != 1) {
                refuse(text("multiple"));
                return;
            }
            matches = exact;
        }
        if (!matches.isEmpty() && selected != matches.getFirst()) {
            choose(matches.getFirst(), false);
        }
    }

    private void edit(Axis axis, int delta) {
        change(() -> ShapeEdits.change(compiled, file, ready.shapes(), selected, all, axis, delta, append));
    }

    private void split(int delta) {
        change(() -> ShapeEdits.split(compiled, file, ready.shapes(), selected, all, boundary, delta));
    }

    private void change(Supplier<String> rewrite) {
        if (!busy() || !compiled.equals(source.get())) {
            refuse(text("dirty"));
            return;
        }
        try {
            pending = rewrite.get();
            replace.accept(pending);
        } catch (ShapeEdits.Refused refused) {
            refuse(refused.reason());
        }
    }

    Optional<BoundingBox> bounds() {
        return busy() ? bounds(selected) : Optional.empty();
    }

    private Optional<BoundingBox> bounds(ShapeTrace node) {
        if (node.scope().isPresent()) {
            return Optional.of(node.scope().get().bounds().moved(offset.getX(), offset.getY(), offset.getZ()));
        }
        return BoundingBox.encapsulatingPositions(ready.draft().cells().stream()
            .filter(cell -> cell.source().path().equals(node.path())).map(cell -> cell.offset().offset(origin)).toList());
    }

    List<ShipScene.Zone> zones() {
        if (!busy() || !all || !editable) {
            return List.of();
        }
        return ready.shapes().stream().filter(this::included).flatMap(node -> bounds(node).stream())
            .map(box -> new ShipScene.Zone(box, ShipLook.PICKED, 0.35f)).toList();
    }

    Map<BlockPos, ShipScene.Handle> handles() {
        Map<BlockPos, ShipScene.Handle> handles = new HashMap<>();
        if (busy() && editable && selected.scope().isPresent()) {
            var frame = selected.scope().get().frame();
            BoundingBox box = bounds().orElseThrow();
            pair(handles, box, frame.right(), Axis.X, Axis.WIDTH);
            pair(handles, box, frame.up(), Axis.Y, Axis.HEIGHT);
            pair(handles, box, frame.forward(), Axis.Z, Axis.DEPTH);
            cut.ifPresent(split -> {
                Vec3 axis = switch (split.axis()) {
                    case X -> frame.right();
                    case Y -> frame.up();
                    case Z -> frame.forward();
                    default -> throw new IllegalArgumentException();
                };
                Direction way = Direction.getNearest(axis.x, axis.y, axis.z);
                if (Vec3.atLowerCornerOf(way.getNormal()).distanceToSqr(axis) > 1e-12) {
                    return;
                }
                int shift = split.shares().subList(0, boundary + 1).stream().mapToInt(Integer::intValue).sum()
                    - split.shares().subList(0, split.selected()).stream().mapToInt(Integer::intValue).sum();
                var start = selected.scope().get().frame().origin().add(Vec3.atLowerCornerOf(offset));
                var at = BlockPos.containing(start.add(axis.scale(shift - 0.5)));
                var pin = BoundingBox.fromCorners(at, at);
                if (!handles.containsKey(at)) {
                    handles.put(at, new ShipScene.Handle(way, ShipScene.Grip.MOVE, pin, drag(this::split)));
                }
            });
        }
        return handles;
    }

    private void pair(Map<BlockPos, ShipScene.Handle> handles, BoundingBox box, Vec3 vector, Axis move, Axis size) {
        Direction way = Direction.getNearest(vector.x, vector.y, vector.z);
        if (Vec3.atLowerCornerOf(way.getNormal()).distanceToSqr(vector) > 1e-12) {
            return;
        }
        int span = way.getAxis().choose(box.getXSpan(), box.getYSpan(), box.getZSpan());
        BlockPos edge = box.getCenter().relative(way, way.getAxisDirection() == Direction.AxisDirection.POSITIVE
            ? (span + 1) / 2 : span / 2 + 1);
        handles.put(edge, new ShipScene.Handle(way, ShipScene.Grip.SIZE, box, drag(steps -> edit(size, steps))));
        handles.put(edge.relative(way, 2),
            new ShipScene.Handle(way, ShipScene.Grip.MOVE, box, drag(steps -> edit(move, steps))));
    }
}

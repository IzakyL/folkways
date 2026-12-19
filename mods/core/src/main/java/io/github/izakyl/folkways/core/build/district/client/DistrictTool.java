package io.github.izakyl.folkways.core.build.district.client;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.draft.client.KnobValues;
import io.github.izakyl.folkways.core.front.api.ui.Cue;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.client.Overhead;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * The district tool of the view from above. A kind is picked among the buttons hanging under the tool and
 * configured in its settings window; then a drag paints its cells with a round brush whose size Ctrl and the wheel change, and a drag with Shift
 * erases them, or, for a right of way, clicks set down the corners of a line of the width chosen. A stroke started on
 * a district of the same kind carries on that district; anywhere else it begins a new one. Base painting stops at
 * other base districts unless set to take their ground; rights of way always cut them. While it is drawn the server
 * is asked what it would plan, and once let go it is painted; what is already built on the way is told to be confirmed first. In
 * creative, what is painted may be finished at once rather than filed as work. Ctrl and a click picks a district to
 * show its card.
 */
final class DistrictTool implements OverheadTools.Handler {

    static final ResourceLocation ID = io.github.izakyl.folkways.core.build.district.DistrictContent.TOOL;
    static final String KEY = "folkways.district.tool.";
    /** The widest brush and line; both grow by a cell each side a notch of the wheel. */
    static final int MOST_BRUSH = 31;
    static final int MOST_WIDTH = 15;
    /** The most cells one stroke may lay, so that what it sends stays small. */
    private static final int MOST_CELLS = 16_384;
    private static final int MOST_POINTS = 64;
    private static final int PREVIEW_TICKS = 5;
    private static final long REFUSAL_MS = 6000;

    static final DistrictTool TOOL = new DistrictTool();

    /** A stroke being dragged: the district it paints or erases, and the cells laid so far. */
    private static final class Stroke {
        final UUID id;
        final DistrictData.Kind kind;
        final boolean erase;
        final boolean continued;
        final int button;
        final Set<SurfaceCell> cells = new LinkedHashSet<>();
        SurfaceCell last;

        Stroke(UUID id, DistrictData.Kind kind, boolean erase, boolean continued, int button, SurfaceCell first) {
            this.id = id;
            this.kind = kind;
            this.erase = erase;
            this.continued = continued;
            this.button = button;
            this.last = first;
        }

        /**
         * The brush laid at a cell. A groundwork keeps only the floor of what it covers, as the server does, so the
         * sides of the trees and steps it is painted over count for nothing against the most a stroke may lay.
         */
        void lay(SurfaceCell at, int size) {
            if (kind.layer() != DistrictData.Layer.GROUNDWORK) {
                Cells.surfaceBrush(cells, at, size);
                return;
            }
            Set<SurfaceCell> dab = new LinkedHashSet<>();
            Cells.surfaceBrush(dab, at, size);
            dab.stream().filter(SurfaceCell::floor).forEach(cells::add);
        }
    }

    /** A line being set down for a right of way. */
    private static final class Line {
        final UUID id;
        final DistrictData.Kind kind;
        final boolean erase;
        final boolean continued;
        final List<SurfaceCell> points = new ArrayList<>();

        Line(UUID id, DistrictData.Kind kind, boolean erase, boolean continued) {
            this.id = id;
            this.kind = kind;
            this.erase = erase;
            this.continued = continued;
        }
    }

    /** What the server would plan for what is being drawn, and the cells in the way. */
    record Preview(int revision, List<DistrictData.Plan> plans, Set<Long> conflicts, String reason) {
    }

    private ResourceLocation chosen;
    private final Map<ResourceLocation, KnobValues> knobs = new HashMap<>();
    private int brush = 3;
    private int width = 3;
    private boolean erasing;
    private boolean autoDamageControl = true;
    /** Whether what is painted takes the ground of the districts already there, rather than stopping at them. */
    private boolean overriding;
    /** In creative, whether what is painted is finished at once rather than filed as work. */
    private boolean completing = true;
    /** A paint waiting on what it would cover: the cells, and what to do once it is confirmed or let go. */
    private Pending pending;

    private record Pending(Set<Long> conflicts, Runnable confirmed, Runnable cancelled) {
    }

    private Stroke stroke;
    private Line line;
    private int lineDrawnRevision = -1;
    private Set<SurfaceCell> lineDrawn = Set.of();
    /** Whether a paint has been sent and not yet answered. */
    private boolean sending;
    private int revision;
    private int asked = -1;
    private boolean previewing;
    private int previewIn;
    private Preview preview;
    private Optional<SurfaceCell> hovered = Optional.empty();
    /** The columns whose readiness is shown now: about the brush, under the stroke and of the district picked. */
    private Set<Long> inspected = Set.of();
    private Set<Long> brushColumns = Set.of();
    private UUID selected;
    private Component refusal;
    private long refusedAt;

    private DistrictTool() {
    }

    // --------------------------------------------------------------------------------------------- what is chosen

    Optional<DistrictData.Kind> kind() {
        List<DistrictData.Kind> kinds = ClientDistricts.kinds();
        Optional<DistrictData.Kind> found = kinds.stream().filter(kind -> kind.id().equals(chosen)).findFirst();
        if (found.isEmpty() && !kinds.isEmpty()) {
            // A base kind to begin with, the first of them as the server lists them.
            DistrictData.Kind first = kinds.stream()
                .min(java.util.Comparator.comparingInt(kind -> kind.layer().ordinal())).orElseThrow();
            chosen = first.id();
            return Optional.of(first);
        }
        return found;
    }

    void choose(ResourceLocation kind) {
        if (!kind.equals(chosen)) {
            DistrictWindow.WINDOW.closeAllPopups();
            chosen = kind;
            dropDrawing();
        }
    }

    KnobValues knobs(DistrictData.Kind kind) {
        return knobs.computeIfAbsent(kind.id(), ignored -> KnobValues.of(kind.knobs()));
    }

    int brush() {
        return brush;
    }

    void brush(int size) {
        brush = Math.max(1, Math.min(MOST_BRUSH, size));
    }

    int width() {
        return width;
    }

    void width(int size) {
        width = Math.max(1, Math.min(MOST_WIDTH, size));
        if (line != null) {
            revision++;
        }
    }

    boolean autoDamageControl() {
        return autoDamageControl;
    }

    void toggleDamageControl() {
        autoDamageControl = !autoDamageControl;
    }

    boolean overriding() {
        return overriding;
    }

    void toggleOverriding() {
        overriding = !overriding;
        revision++;
    }

    boolean completing() {
        return completing;
    }

    void toggleCompleting() {
        completing = !completing;
    }

    private static boolean creative() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && minecraft.player.isCreative();
    }

    boolean erasing() {
        return erasing;
    }

    void erasing(boolean erase) {
        erasing = erase;
    }

    Optional<UUID> selected() {
        return Optional.ofNullable(selected);
    }

    void select(UUID district) {
        selected = district;
    }

    Optional<Component> refusal() {
        return refusal != null && net.minecraft.Util.getMillis() - refusedAt < REFUSAL_MS
            ? Optional.of(refusal) : Optional.empty();
    }

    void refuse(String reason) {
        refusal = reason(reason);
        refusedAt = net.minecraft.Util.getMillis();
    }

    static Component reason(String reason) {
        return Component.translatableWithFallback("folkways.district.reason." + reason, reason.replace('_', ' '));
    }

    // ----------------------------------------------------------------------------------------- what is drawn now

    /** The cells being drawn, as the stroke or the line lays them. */
    Set<SurfaceCell> drawn() {
        if (stroke != null) {
            return stroke.cells;
        }
        if (line != null) {
            if (lineDrawnRevision != revision) {
                lineDrawn = Cells.surfaceLine(line.points, width);
                lineDrawnRevision = revision;
            }
            return lineDrawn;
        }
        return Set.of();
    }

    boolean drawingErase() {
        return stroke != null ? stroke.erase : line != null && line.erase;
    }

    List<SurfaceCell> points() {
        return line == null ? List.of() : List.copyOf(line.points);
    }

    Optional<SurfaceCell> hovered() {
        return hovered;
    }

    Set<Long> inspected() {
        return inspected;
    }

    Set<Long> brushColumns() {
        return brushColumns;
    }

    boolean warnsGround() {
        return kind().map(kind -> kind.layer() == DistrictData.Layer.BASE && kind.hasLots()).orElse(false)
            && !erasing && !Screen.hasShiftDown() && !drawingErase();
    }

    /** How far round the brush the ground is read, so the player sees what lies ahead of the stroke. */
    private static final int LOOK_AROUND = 6;

    /**
     * The ground worth telling ready or not: what is painted on lies under a base district or groundwork, and only
     * such kinds build on the floor. About the brush, along the stroke, and over the district picked.
     */
    private Set<Long> inspecting() {
        Optional<DistrictData.Kind> kind = kind();
        if (kind.isEmpty() || kind.get().layer() == DistrictData.Layer.RIGHT_OF_WAY) {
            return Set.of();
        }
        Set<Long> cells = new java.util.LinkedHashSet<>(brushColumns);
        hovered.ifPresent(cell -> Cells.brush(cells, cell.x(), cell.z(), brush + 2 * LOOK_AROUND));
        if (stroke != null) {
            stroke.cells.forEach(cell -> cells.add(Cells.of(cell.x(), cell.z())));
        }
        Optional.ofNullable(selected).flatMap(ClientDistricts::district).ifPresent(plan ->
            plan.cells().stream().limit(4096).forEach(cells::add));
        return cells;
    }

    /** What the server would plan for what is drawn, while it is still what was asked about. */
    Optional<Preview> preview() {
        return Optional.ofNullable(preview).filter(seen -> stroke != null || line != null || sending);
    }

    /** The districts the preview stands in for, which are not drawn as they were. */
    Set<UUID> previewed() {
        Set<UUID> ids = new java.util.HashSet<>();
        preview().ifPresent(seen -> seen.plans().forEach(plan -> plan.id().ifPresent(ids::add)));
        if (stroke != null) {
            ids.add(stroke.id);
        } else if (line != null) {
            ids.add(line.id);
        }
        return ids;
    }

    /** The district being drawn, while it is. */
    Optional<UUID> drawing() {
        return stroke != null ? Optional.of(stroke.id) : line != null ? Optional.of(line.id) : Optional.empty();
    }

    // ------------------------------------------------------------------------------------------------ the pointer

    private static Optional<SurfaceCell> cellAt(double mouseX, double mouseY) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return Optional.empty();
        }
        return Overhead.screenRay(mouseX, mouseY).flatMap(ray -> {
            Vec3 end = ray.origin().add(ray.direction().scale(512));
            return SurfaceCell.struck(minecraft.level, ray.origin(), end, minecraft.player);
        });
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT && button != InputConstants.MOUSE_BUTTON_RIGHT) {
            return false;
        }
        if (DistrictWindow.WINDOW.covers(mouseX, mouseY)) {
            return true;
        }
        Optional<SurfaceCell> at = cellAt(mouseX, mouseY);
        Optional<DistrictData.Kind> kind = kind();
        if (at.isEmpty() || sending) {
            return true;
        }
        SurfaceCell cell = at.get();
        int x = cell.x();
        int z = cell.z();
        if (Screen.hasControlDown()) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                selected = ClientDistricts.at(cell).flatMap(DistrictData.Plan::id).orElse(null);
            }
            return true;
        }
        if (kind.isEmpty()) {
            return true;
        }
        // The right button steps back: the last corner of a line, else out of the tool. Shift erases.
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            if (line != null) {
                undo();
            } else if (stroke == null) {
                OverheadTools.deselect();
            }
            return true;
        }
        boolean erase = erasing || Screen.hasShiftDown();
        if (kind.get().drawnAsLine() && !erase) {
            point(kind.get(), cell);
            return true;
        }
        Optional<DistrictData.Plan> under = ClientDistricts.at(cell);
        UUID id;
        DistrictData.Kind picked = kind.get();
        DistrictData.Kind painted = picked;
        boolean continued;
        if (erase) {
            // An erasing stroke takes cells from the district it begins on, of whatever kind.
            Optional<DistrictData.Plan> target = under.or(() -> ClientDistricts.near().stream()
                .filter(plan -> plan.kind().equals(picked.id()) && plan.covers(x, z)).findFirst());
            if (target.isEmpty()) {
                return true;
            }
            id = target.get().id().orElseThrow();
            painted = ClientDistricts.kind(target.get().kind()).orElse(painted);
            continued = true;
        } else {
            // A stroke carries on the district of its kind it begins on, or the first its brush reaches into.
            Set<SurfaceCell> dab = new LinkedHashSet<>();
            Cells.surfaceBrush(dab, cell, picked.drawnAsLine() ? width : brush);
            Optional<DistrictData.Plan> same = under.filter(plan -> sameKnobs(picked, plan))
                .or(() -> ClientDistricts.near().stream().filter(plan -> sameKnobs(picked, plan))
                    .filter(plan -> Districts.touches(dab, plan.surfaces())).findFirst());
            continued = same.isPresent();
            id = same.flatMap(DistrictData.Plan::id).orElseGet(UUID::randomUUID);
        }
        stroke = new Stroke(id, painted, erase, continued, button, cell);
        stroke.lay(cell, painted.drawnAsLine() ? width : brush);
        revision++;
        preview = null;
        return true;
    }

    private boolean sameKnobs(DistrictData.Kind kind, DistrictData.Plan plan) {
        return plan.kind().equals(kind.id()) && knobs(kind).save(kind.schema(knobs(kind)))
            .equals(KnobValues.restore(kind.schema(plan.knobs()), plan.knobs()).save(kind.schema(plan.knobs())));
    }

    private void point(DistrictData.Kind kind, SurfaceCell cell) {
        if (line == null) {
            Optional<DistrictData.Plan> same = ClientDistricts.at(cell)
                .filter(plan -> sameKnobs(kind, plan));
            line = new Line(same.flatMap(DistrictData.Plan::id).orElseGet(UUID::randomUUID), kind, erasing,
                same.isPresent());
            preview = null;
        }
        if (line.points.size() >= MOST_POINTS) {
            refuse("too_many_points");
            return;
        }
        if (!line.points.isEmpty() && line.points.get(line.points.size() - 1).equals(cell)) {
            return;
        }
        line.points.add(cell);
        revision++;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (stroke == null || stroke.button != button) {
            return true;
        }
        cellAt(mouseX, mouseY).ifPresent(cell -> {
            if (cell.equals(stroke.last)) {
                return;
            }
            int size = stroke.kind.drawnAsLine() ? width : brush;
            for (SurfaceCell walked : Cells.surfaceBetween(stroke.last, cell)) {
                stroke.lay(walked, size);
            }
            stroke.last = cell;
            if (stroke.cells.size() > MOST_CELLS) {
                refuse("district_too_large");
                stroke = null;
                return;
            }
            revision++;
        });
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (stroke != null && stroke.button == button) {
            Stroke done = stroke;
            JsonObject args = args(done.id, done.kind, done.continued, done.erase);
            args.addProperty("cells", Cells.surfaceWritten(done.cells));
            send(args, done.id, done.erase);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (!Screen.hasControlDown() || scrollY == 0) {
            return false;
        }
        // A notch grows or shrinks the brush by a cell on each side; the brush is always centred on a cell.
        int step = scrollY > 0 ? 2 : -2;
        boolean lined = kind().map(DistrictData.Kind::drawnAsLine).orElse(false);
        if (lined) {
            width((width | 1) + step);
        } else {
            brush((brush | 1) + step);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (DistrictWindow.WINDOW.typing() && keyCode != InputConstants.KEY_ESCAPE) {
            return false;
        }
        switch (keyCode) {
            case InputConstants.KEY_ESCAPE -> {
                if (DistrictWindow.WINDOW.closePopup() || cancelPending()) {
                    return true;
                }
                if (line != null || stroke != null) {
                    dropDrawing();
                    return true;
                }
                if (selected != null) {
                    selected = null;
                    return true;
                }
                return false;
            }
            case InputConstants.KEY_BACKSPACE, InputConstants.KEY_DELETE -> {
                if (line != null) {
                    undo();
                } else if (stroke != null) {
                    dropDrawing();
                } else {
                    selected = null;
                }
                return true;
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                if (confirmPending()) {
                    return true;
                }
                if (line != null) {
                    finish();
                    return true;
                }
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    // ------------------------------------------------------------------------------------------------- painting

    /** Paints the line set down so far. */
    void finish() {
        if (line == null || line.points.isEmpty() || sending) {
            return;
        }
        Line done = line;
        JsonObject args = args(done.id, done.kind, done.continued, done.erase);
        args.addProperty("cells", Cells.surfaceWritten(Cells.surfaceLine(done.points, width)));
        send(args, done.id, done.erase);
    }

    /** Takes back the corner set down last. */
    void undo() {
        if (line != null) {
            line.points.remove(line.points.size() - 1);
            revision++;
            if (line.points.isEmpty()) {
                dropDrawing();
            }
        }
    }

    void dropDrawing() {
        stroke = null;
        line = null;
        preview = null;
        revision++;
    }

    private JsonObject args(UUID id, DistrictData.Kind kind, boolean continued, boolean erase) {
        JsonObject args = new JsonObject();
        args.addProperty("id", id.toString());
        args.addProperty("kind", kind.id().toString());
        // A district carried on keeps its own knobs; a new one takes those set in the tool.
        if (!continued && !erase) {
            args.addProperty("knobs", knobs(kind).save(kind.schema(knobs(kind))).toString());
        }
        args.addProperty("erase", erase);
        args.addProperty("autoDamageControl", autoDamageControl);
        args.addProperty("overlap", overriding ? "override" : "blocked");
        // Only a creative player may have it finished at once; anyone else's is filed as work.
        if (creative()) {
            args.addProperty("realize", completing ? "print" : "build");
        }
        args.addProperty("confirm", false);
        return args;
    }

    private void send(JsonObject args, UUID id, boolean erase) {
        sending = ClientDistricts.ask("paint", args, reply -> painted(args, id, erase, reply));
        if (!sending) {
            dropDrawing();
        }
    }

    private void painted(JsonObject args, UUID id, boolean erase, JsonObject reply) {
        sending = false;
        if (applied(reply)) {
            dropDrawing();
            refusal = null;
            if (!erase) {
                selected = DistrictData.array(reply, "districts").asList().stream()
                    .map(element -> DistrictData.plan(element, Optional.empty())).flatMap(Optional::stream)
                    .filter(plan -> plan.kind().toString().equals(args.get("kind").getAsString()))
                    .reduce((first, last) -> last).flatMap(DistrictData.Plan::id).orElse(id);
            } else if (ClientDistricts.district(id).isEmpty() && id.equals(selected)) {
                selected = null;
            }
            return;
        }
        String reason = DistrictData.string(reply, "reason", "");
        Set<Long> conflicts = DistrictData.cells(reply.get("conflicts"));
        if (reason.equals("confirm_required") && !conflicts.isEmpty()) {
            preview = new Preview(revision, preview == null ? List.of() : preview.plans(), conflicts, reason);
            confirm(conflicts, () -> {
                args.addProperty("confirm", true);
                send(args, id, erase);
            }, this::dropDrawing);
            return;
        }
        refuse(reason.isEmpty() ? "refused" : reason);
        dropDrawing();
    }

    /**
     * Holds the paint until what stands on the cells it would cover, drawn red on the ground, is confirmed (Enter)
     * or let go (Escape), by the buttons along the bottom.
     */
    private void confirm(Set<Long> conflicts, Runnable confirmed, Runnable cancelled) {
        if (pending != null) {
            pending.cancelled().run();
        }
        pending = new Pending(Set.copyOf(conflicts), confirmed, cancelled);
    }

    /** Paints the stroke waiting on its conflicts; false when none waits. */
    boolean confirmPending() {
        Pending waiting = pending;
        if (waiting == null) {
            return false;
        }
        pending = null;
        waiting.confirmed().run();
        return true;
    }

    /** Lets go of the stroke waiting on its conflicts; false when none waits. */
    boolean cancelPending() {
        Pending waiting = pending;
        if (waiting == null) {
            return false;
        }
        pending = null;
        waiting.cancelled().run();
        return true;
    }

    static boolean applied(JsonObject reply) {
        return reply.has("applied") && reply.get("applied").getAsBoolean();
    }

    // ---------------------------------------------------------------------------------------------- the preview

    void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (!OverheadTools.selected().map(tool -> tool.id().equals(ID)).orElse(false) || !Overhead.activeScreen()) {
            hovered = Optional.empty();
            brushColumns = Set.of();
            return;
        }
        double mouseX = minecraft.mouseHandler.xpos() * minecraft.getWindow().getGuiScaledWidth()
            / minecraft.getWindow().getScreenWidth();
        double mouseY = minecraft.mouseHandler.ypos() * minecraft.getWindow().getGuiScaledHeight()
            / minecraft.getWindow().getScreenHeight();
        // Over the view's buttons or an open picker the brush is not on the ground.
        double x = mouseX;
        double y = mouseY;
        boolean onButton = minecraft.screen != null && minecraft.screen.children().stream()
            .anyMatch(child -> child instanceof net.minecraft.client.gui.components.AbstractWidget
                && child.isMouseOver(x, y));
        hovered = onButton || DistrictWindow.WINDOW.covers(mouseX, mouseY) ? Optional.empty()
            : cellAt(mouseX, mouseY);
        brushColumns = Set.of();
        if (warnsGround() && hovered.isPresent()) {
            Set<SurfaceCell> surfaces = new java.util.HashSet<>();
            Cells.surfaceBrush(surfaces, hovered.get(), brush);
            Set<Long> columns = new java.util.LinkedHashSet<>();
            surfaces.forEach(cell -> columns.add(Cells.of(cell.x(), cell.z())));
            brushColumns = columns;
        }
        inspected = inspecting();
        ClientGround.want(inspected);
        if (--previewIn > 0 || previewing || sending || revision == asked || (stroke == null && line == null)
            || !ClientDistricts.previews()) {
            return;
        }
        JsonObject args;
        if (stroke != null) {
            args = args(stroke.id, stroke.kind, stroke.continued, stroke.erase);
            args.addProperty("cells", Cells.surfaceWritten(stroke.cells));
        } else {
            args = args(line.id, line.kind, line.continued, line.erase);
            args.addProperty("cells", Cells.surfaceWritten(drawn()));
        }
        args.addProperty("preview", true);
        int seen = revision;
        UUID id = stroke != null ? stroke.id : line.id;
        previewing = ClientDistricts.ask("paint", args, reply -> previewed(seen, id, reply));
        asked = seen;
        previewIn = PREVIEW_TICKS;
    }

    private void previewed(int seen, UUID id, JsonObject reply) {
        previewing = false;
        if (stroke == null && line == null) {
            return;
        }
        List<DistrictData.Plan> plans = new ArrayList<>();
        DistrictData.array(reply, "districts").forEach(element -> DistrictData.plan(element,
            element.isJsonObject() && element.getAsJsonObject().has("id") ? Optional.empty() : Optional.of(id))
            .ifPresent(plans::add));
        preview = new Preview(seen, List.copyOf(plans), DistrictData.cells(reply.get("conflicts")),
            DistrictData.string(reply, "reason", ""));
    }

    // ---------------------------------------------------------------------------------- the view's own controls

    @Override
    public List<Cue> cues() {
        boolean lined = kind().map(DistrictData.Kind::drawnAsLine).orElse(false);
        List<Cue> cues = new ArrayList<>();
        if (lined) {
            cues.add(Cue.of(KEY + "hint.point", Cue.Key.CLICK));
            if (line != null) {
                cues.add(Cue.of(KEY + "hint.finish", Cue.Key.ENTER));
            } else {
                cues.add(Cue.of(KEY + "hint.erase", Cue.Key.SNEAK, Cue.Key.CLICK, Cue.Key.DRAG));
            }
            cues.add(Cue.of(KEY + "hint.width", Cue.Key.MODIFIER, Cue.Key.WHEEL));
        } else {
            cues.add(Cue.of(erasing ? KEY + "hint.erase" : KEY + "hint.paint", Cue.Key.CLICK, Cue.Key.DRAG));
            cues.add(Cue.of(KEY + "hint.erase", Cue.Key.SNEAK, Cue.Key.CLICK, Cue.Key.DRAG));
            cues.add(Cue.of(KEY + "hint.brush", Cue.Key.MODIFIER, Cue.Key.WHEEL));
        }
        cues.add(Cue.of(KEY + "hint.select", Cue.Key.MODIFIER, Cue.Key.CLICK));
        return cues;
    }

    /** Shift erases while a stroke is drawn, so it holds the camera still rather than taking it down. */
    @Override
    public boolean blocksCameraDescent() {
        return stroke != null;
    }

    @Override
    public boolean compactHints() {
        return true;
    }

    /**
     * The kinds by layer in a row, then how the brush paints: the left button's pen, a settings window, and
     * whether damage is mended, other districts are painted over, and, in creative, the paint finished at once.
     */
    @Override
    public List<List<OverheadTools.Option>> options() {
        List<DistrictData.Kind> kinds = ClientDistricts.kinds();
        if (kinds.isEmpty()) {
            return List.of();
        }
        Optional<DistrictData.Kind> picked = kind();
        List<OverheadTools.Option> chosen = new ArrayList<>();
        for (DistrictData.Layer layer : DistrictData.Layer.values()) {
            boolean first = true;
            for (DistrictData.Kind each : kinds.stream().filter(kind -> kind.layer() == layer).toList()) {
                OverheadTools.Option option = OverheadTools.Option.of(each.title(), icon(each),
                    () -> each.id().equals(chosen()), () -> choose(each.id())).tip(layer.title());
                chosen.add(first && !chosen.isEmpty() ? option.setApart() : option);
                first = false;
            }
        }
        List<OverheadTools.Option> how = new ArrayList<>();
        how.add(OverheadTools.Option.of(Component.translatable("folkways.district.pen.paint"), ItemStack.EMPTY,
            () -> !erasing, () -> erasing(false)));
        how.add(OverheadTools.Option.of(Component.translatable("folkways.district.pen.erase"), ItemStack.EMPTY,
            () -> erasing, () -> erasing(true)).tip(Component.translatable(KEY + "option.erase.tip")));
        if (picked.isPresent()) {
            how.add(OverheadTools.Option.of(Component.translatable("folkways.district.knobs"), ItemStack.EMPTY,
                () -> false, () -> kind().ifPresent(kind -> DistrictWindow.WINDOW.settings(kind, knobs(kind),
                    values -> knobs.put(kind.id(), values)))).setApart());
        }
        how.add(OverheadTools.Option.of(Component.translatable(KEY + "option.damage_control"), ItemStack.EMPTY,
            this::autoDamageControl, this::toggleDamageControl)
            .tip(Component.translatable(KEY + "option.damage_control.tip")).setApart());
        if (picked.isPresent()) {
            how.add(OverheadTools.Option.of(Component.translatable(KEY + "option.override"), ItemStack.EMPTY,
                this::overriding, this::toggleOverriding)
                .tip(Component.translatable(KEY + "option.override.tip")));
        }
        if (creative()) {
            how.add(OverheadTools.Option.of(Component.translatable(KEY + "option.complete"), ItemStack.EMPTY,
                this::completing, this::toggleCompleting)
                .tip(Component.translatable(KEY + "option.complete.tip")));
        }
        return List.of(chosen, how);
    }

    private ResourceLocation chosen() {
        return chosen;
    }

    /** A kind's icon by the layer it is on; a kind names none of its own. */
    static ItemStack icon(DistrictData.Kind kind) {
        return new ItemStack(switch (kind.layer()) {
            case BASE -> Items.GRASS_BLOCK;
            case RIGHT_OF_WAY -> Items.DIRT_PATH;
            case GROUNDWORK -> Items.IRON_SHOVEL;
        });
    }

    @Override
    public List<OverheadTools.Action> actions() {
        if (pending != null) {
            return List.of(
                OverheadTools.Action.of("folkways.district.conflict.confirm", this::confirmPending, Cue.Key.ENTER),
                OverheadTools.Action.of("folkways.action.cancel", this::cancelPending, Cue.Key.ESCAPE));
        }
        if (line == null) {
            return List.of();
        }
        return List.of(
            OverheadTools.Action.of(KEY + "finish", this::finish, Cue.Key.ENTER),
            OverheadTools.Action.of("folkways.keys.undo", this::undo, Cue.Key.BACKSPACE),
            OverheadTools.Action.of("folkways.keys.discard", this::dropDrawing, Cue.Key.ESCAPE));
    }

    @Override
    public Optional<Component> status() {
        Optional<Component> refused = refusal();
        if (refused.isPresent()) {
            return Optional.of(refused.get().copy().withStyle(ChatFormatting.RED));
        }
        Optional<DistrictData.Kind> kind = kind();
        if (kind.isEmpty()) {
            return Optional.of(Component.translatable(KEY + "no_kinds"));
        }
        Component name = kind.get().title();
        if (pending != null) {
            return Optional.of(Component.translatable(KEY + "status.conflict", name, pending.conflicts().size())
                .withStyle(ChatFormatting.GOLD));
        }
        if (sending) {
            return Optional.of(Component.translatable(KEY + "status.sending", name));
        }
        if (stroke != null || line != null) {
            int cells = drawn().size();
            Component told = Component.translatable(drawingErase() ? KEY + "status.erasing" : KEY + "status.painting",
                (stroke != null ? stroke.kind : line.kind).title(), cells);
            Optional<Preview> seen = preview();
            if (seen.isPresent() && !seen.get().reason().isEmpty()) {
                return Optional.of(told.copy().append(" · ")
                    .append(reason(seen.get().reason()).copy().withStyle(ChatFormatting.RED)));
            }
            int lots = seen.map(shown -> shown.plans().stream().mapToInt(plan -> plan.lots().size()).sum()).orElse(0);
            return Optional.of(lots == 0 ? told
                : told.copy().append(" · ").append(Component.translatable(KEY + "status.lots", lots)));
        }
        Component idle = kind.get().drawnAsLine()
            ? Component.translatable(KEY + "status.line", name, width)
            : Component.translatable(KEY + "status.brush", name, brush);
        return Optional.of(hovered.map(cell -> withGround(idle, cell)).orElse(idle));
    }

    /** What keeps the ground under the brush from being built on, told after what the tool is set to. */
    private Component withGround(Component told, SurfaceCell cell) {
        if (inspected.isEmpty()) {
            return told;
        }
        Set<Long> under = new java.util.HashSet<>();
        if (warnsGround()) {
            under.addAll(brushColumns);
        } else {
            Cells.brush(under, cell.x(), cell.z(), brush);
        }
        Map<String, Integer> flaws = ClientGround.tally(under);
        if (flaws.isEmpty()) {
            return told;
        }
        return told.copy().append(" · ").append(Component.translatable(KEY + "status.ground", groundReasons(flaws)));
    }

    static Component groundReasons(Map<String, Integer> flaws) {
        net.minecraft.network.chat.MutableComponent listed = Component.empty();
        boolean first = true;
        for (Map.Entry<String, Integer> flaw : flaws.entrySet()) {
            if (!first) {
                listed.append(Component.translatable(KEY + "status.ground.separator"));
            }
            first = false;
            listed.append(Component.translatable(KEY + "status.ground.flaw", ClientGround.name(flaw.getKey()),
                flaw.getValue()));
        }
        return listed;
    }

    @Override
    public boolean showResidentCard(UUID resident) {
        return stroke == null && line == null;
    }

    @Override
    public void renderOverlay(GuiGraphics graphics, float partialTick) {
        DistrictOverlay.labels(graphics);
    }

    @Override
    public void cancelPointer() {
        stroke = null;
        preview = line == null ? null : preview;
    }

    @Override
    public void cancel() {
        pending = null;
        dropDrawing();
        sending = false;
        previewing = false;
    }

    void reset() {
        cancel();
        pending = null;
        selected = null;
        refusal = null;
        knobs.clear();
        chosen = null;
        inspected = Set.of();
        brushColumns = Set.of();
        ClientGround.reset();
    }
}

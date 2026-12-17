package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.front.api.ui.Inks;
import io.github.izakyl.folkways.core.front.api.ui.Plates;
import io.github.izakyl.folkways.core.front.api.ui.Signs.Sign;
import io.github.izakyl.folkways.core.front.client.ColonyLookCard.Row;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

/**
 * The marks the view from above sets in control mode, one over each thing that can be worked from there: a diamond
 * where a facility has controls, a small dot where it only tells something, red while it warns. A mark behind blocks
 * is drawn faint. The pointer over a mark tells what its facility's card says in one line; a click opens its menu
 * ({@link ControlMenus}). A facility whose menu is open, or which warns, is marked at the screen's edge while it is off
 * it, and a click on that marker brings the camera back to it.
 */
public final class ControlMarks {
    /** How many marks a frame looks again at what stands between them and the camera. */
    private static final int LOOKS_PER_FRAME = 24;
    /** A diamond's half-diagonal, a dot's radius, and how much more under the pointer, in GUI pixels. */
    private static final int DIAMOND = 3;
    private static final int DOT = 2;
    private static final int HOVER_GROW = 1;
    /** How far a mark answers the pointer beyond what it draws, in GUI pixels. */
    private static final int REACH = 3;
    /** How far in from the screen's edge an edge marker stands, clear of the zoom bar, in GUI pixels. */
    private static final int EDGE_INSET = 26;
    /** How faint a mark behind blocks is. */
    private static final float HIDDEN_ALPHA = 0.45F;
    /** How wide the pointer's line runs, in GUI pixels. */
    private static final int LINE_ROOM = 180;
    /** The plate's glass, nearly opaque, about each mark so it reads on bright ground. */
    private static final int OUTLINE = Plates.color(0.88F);

    /** What a mark is of: the facility, its card's rows, and whether it warns. */
    public record Tag(UUID id, boolean alarm) {
    }

    record Queued(Vec3 anchor, List<Row> rows, Tag tag) {
    }

    /** Which edge an off-screen marker stands at. */
    public enum Side { LEFT, TOP, RIGHT, BOTTOM }

    /** What a click from above lands on among the marks. */
    public sealed interface Hit {
        UUID id();

        record Mark(UUID id) implements Hit {
        }

        record Edge(UUID id, Vec3 at) implements Hit {
        }
    }

    /**
     * A mark the last frame drew, for what checks them: its facility, whether it is an edge marker, whether the
     * facility has controls, whether its menu is open, whether it warns and whether blocks hide it, and where it stood
     * in GUI pixels.
     */
    public record Shown(UUID id, boolean edge, boolean controls, boolean open, boolean alarm, boolean hidden, float x,
            float y) {
    }

    private record Drawn(Queued mark, float x, float y, boolean hidden, Optional<Side> edge) {
    }

    private record Look(boolean hidden, long frame) {
    }

    private static final Map<UUID, Look> LOOKS = new HashMap<>();
    private static final List<Drawn> DRAWN = new ArrayList<>();
    private static final Map<UUID, Queued> MARKED = new HashMap<>();
    private static long frame;

    private ControlMarks() {
    }

    // ------------------------------------------------------------------------------------------------ clicks

    /** What mark of the last frame is at this point of the screen, the one drawn last on top. */
    public static Optional<Hit> at(double x, double y) {
        for (int index = DRAWN.size() - 1; index >= 0; index--) {
            Drawn drawn = DRAWN.get(index);
            int reach = DIAMOND + HOVER_GROW + REACH;
            if (Math.abs(drawn.x() - x) <= reach && Math.abs(drawn.y() - y) <= reach) {
                UUID id = drawn.mark().tag().id();
                return Optional.of(drawn.edge().isPresent() ? new Hit.Edge(id, drawn.mark().anchor())
                    : new Hit.Mark(id));
            }
        }
        return Optional.empty();
    }

    /** What a click on a mark does: opens or closes its menu, or brings the camera to an edge marker's facility. */
    public static boolean press(double x, double y) {
        Optional<Hit> hit = at(x, y);
        if (hit.isEmpty()) {
            return false;
        }
        switch (hit.get()) {
            case Hit.Mark mark -> ControlMenus.toggle(mark.id());
            case Hit.Edge edge -> Overhead.lookAt(edge.at());
        }
        return true;
    }

    /** Where a facility's mark stood on the screen last frame, in GUI pixels; empty while it was off the screen. */
    static Optional<Vector2f> where(UUID facility) {
        for (Drawn drawn : DRAWN) {
            if (drawn.edge().isEmpty() && drawn.mark().tag().id().equals(facility)) {
                return Optional.of(new Vector2f(drawn.x(), drawn.y()));
            }
        }
        return Optional.empty();
    }

    /** Where every mark on the screen stood last frame, in GUI pixels. */
    static Map<UUID, Vector2f> onScreen() {
        Map<UUID, Vector2f> marks = new HashMap<>();
        for (Drawn drawn : DRAWN) {
            if (drawn.edge().isEmpty()) {
                marks.put(drawn.mark().tag().id(), new Vector2f(drawn.x(), drawn.y()));
            }
        }
        return marks;
    }

    /** Whether a facility was marked last frame, on the screen or off it. */
    static boolean marked(UUID facility) {
        return MARKED.containsKey(facility);
    }

    /** What a facility's card says, as its mark last carried it. */
    static List<Row> rows(UUID facility) {
        Queued mark = MARKED.get(facility);
        return mark == null ? List.of() : mark.rows();
    }

    /** The marks the last frame drew, in drawing order, for what checks them. */
    public static List<Shown> shown() {
        return DRAWN.stream().map(drawn -> new Shown(drawn.mark().tag().id(), drawn.edge().isPresent(),
            ControlMenus.controls(drawn.mark().tag().id()), ControlMenus.isOpen(drawn.mark().tag().id()),
            drawn.mark().tag().alarm(), drawn.hidden(), drawn.x(), drawn.y())).toList();
    }

    static void none() {
        DRAWN.clear();
        LOOKS.clear();
        MARKED.clear();
    }

    // ------------------------------------------------------------------------------------------------ placing

    /**
     * Finds where this frame's marks stand on the screen, in GUI pixels, and what of them blocks hide; they are drawn
     * over the view by {@link #render}. {@code screen} is the view plane at unit depth.
     */
    static void flush(Minecraft minecraft, Vec3 camera, float[] screen, List<Queued> queued) {
        DRAWN.clear();
        MARKED.clear();
        frame++;
        queued.forEach(mark -> MARKED.put(mark.tag().id(), mark));
        LOOKS.keySet().retainAll(MARKED.keySet());
        if (queued.isEmpty()) {
            return;
        }
        Camera view = minecraft.gameRenderer.getMainCamera();
        Quaternionf toView = new Quaternionf(view.rotation()).conjugate();
        int width = minecraft.getWindow().getGuiScaledWidth();
        int height = minecraft.getWindow().getGuiScaledHeight();
        float pixelsX = width / (screen[2] - screen[0]);
        float pixelsY = height / (screen[3] - screen[1]);
        boolean[] hidden = looks(minecraft.level, view, queued);
        List<Drawn> marks = new ArrayList<>();
        List<Drawn> edges = new ArrayList<>();
        for (int index = 0; index < queued.size(); index++) {
            Queued mark = queued.get(index);
            Vector3f point = toView.transform(mark.anchor().subtract(camera).toVector3f());
            float depth = -point.z();
            float x;
            float y;
            if (depth > 0) {
                x = (point.x() / depth - screen[0]) * pixelsX;
                y = (screen[3] - point.y() / depth) * pixelsY;
                if (x >= 0 && x <= width && y >= 0 && y <= height) {
                    marks.add(new Drawn(mark, x, y, hidden[index], Optional.empty()));
                    continue;
                }
            } else {
                // Behind the camera: toward the side it is on, far past the edge.
                x = width / 2.0F + point.x() * width;
                y = height / 2.0F - point.y() * height;
            }
            UUID id = mark.tag().id();
            if (ControlMenus.isOpen(id) || mark.tag().alarm()) {
                edges.add(edge(mark, x, y, width, height));
            }
        }
        // The nearer over the farther; an open menu's mark and a warning over the rest.
        marks.sort(Comparator.<Drawn>comparingInt(drawn -> rank(drawn.mark().tag()))
            .thenComparing(drawn -> -drawn.mark().anchor().distanceToSqr(camera)));
        DRAWN.addAll(marks);
        DRAWN.addAll(edges);
    }

    private static int rank(Tag tag) {
        return (ControlMenus.isOpen(tag.id()) ? 2 : 0) + (tag.alarm() ? 1 : 0);
    }

    // Where the line from the screen's middle toward the point leaves the screen, a little inside it.
    private static Drawn edge(Queued mark, float x, float y, int width, int height) {
        float cx = width / 2.0F;
        float cy = height / 2.0F;
        float dx = x - cx;
        float dy = y - cy;
        float halfX = cx - EDGE_INSET;
        float halfY = cy - EDGE_INSET;
        float scale = Math.min(dx == 0 ? Float.MAX_VALUE : halfX / Math.abs(dx),
            dy == 0 ? Float.MAX_VALUE : halfY / Math.abs(dy));
        float ex = cx + dx * scale;
        float ey = cy + dy * scale;
        Side side = Math.abs(dx) * halfY >= Math.abs(dy) * halfX ? (dx < 0 ? Side.LEFT : Side.RIGHT)
            : (dy < 0 ? Side.TOP : Side.BOTTOM);
        return new Drawn(mark, ex, ey, false, Optional.of(side));
    }

    /**
     * Whether blocks stand between each mark and the camera: looked at afresh for at most {@link #LOOKS_PER_FRAME}
     * marks a frame, those looked at longest ago first, and otherwise as last seen.
     */
    private static boolean[] looks(ClientLevel level, Camera view, List<Queued> queued) {
        boolean[] hidden = new boolean[queued.size()];
        List<Integer> stale = new ArrayList<>();
        for (int index = 0; index < queued.size(); index++) {
            Look look = LOOKS.get(queued.get(index).tag().id());
            hidden[index] = look != null && look.hidden();
            if (look == null || look.frame() < frame) {
                stale.add(index);
            }
        }
        stale.sort(Comparator.comparingLong(index -> {
            Look look = LOOKS.get(queued.get(index).tag().id());
            return look == null ? -1 : look.frame();
        }));
        Vec3 camera = view.getPosition();
        for (int at = 0; at < Math.min(stale.size(), LOOKS_PER_FRAME); at++) {
            int index = stale.get(at);
            Queued mark = queued.get(index);
            BlockHitResult hit = level.clip(new ClipContext(camera, mark.anchor(), ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
            hidden[index] = hit.getType() == HitResult.Type.BLOCK
                && camera.distanceToSqr(hit.getLocation()) < camera.distanceToSqr(mark.anchor()) - 0.01D;
            LOOKS.put(mark.tag().id(), new Look(hidden[index], frame));
        }
        return hidden;
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /** Draws the marks over the view, and the line the one under the pointer tells. */
    public static void render(GuiGraphics graphics, int mouseX, int mouseY, boolean pointing) {
        if (DRAWN.isEmpty()) {
            return;
        }
        Optional<Hit> hovered = pointing ? at(mouseX, mouseY) : Optional.empty();
        Drawn over = null;
        for (Drawn drawn : DRAWN) {
            UUID id = drawn.mark().tag().id();
            boolean hover = hovered.filter(hit -> hit.id().equals(id)
                && hit instanceof Hit.Edge == drawn.edge().isPresent()).isPresent();
            if (hover) {
                over = drawn;
            }
            boolean open = ControlMenus.isOpen(id);
            int fill = drawn.mark().tag().alarm() ? Inks.BAD : open ? Inks.SELECTED : Inks.TEXT;
            float alpha = drawn.hidden() && !open && !hover ? HIDDEN_ALPHA : 1.0F;
            int x = Math.round(drawn.x());
            int y = Math.round(drawn.y());
            if (drawn.edge().isPresent()) {
                arrow(graphics, x, y, drawn.edge().get(), fade(fill, alpha), hover);
                continue;
            }
            boolean controls = ControlMenus.controls(id);
            int size = (controls ? DIAMOND : DOT) + (hover || open ? HOVER_GROW : 0);
            if (open) {
                // An open menu's mark wears a ring, which its menu's lead starts from.
                diamond(graphics, x, y, size + 3, fade(OUTLINE, alpha));
                diamond(graphics, x, y, size + 2, fade(Inks.SELECTED, alpha));
            }
            if (controls) {
                diamond(graphics, x, y, size + 1, fade(OUTLINE, alpha));
                diamond(graphics, x, y, size, fade(fill, alpha));
            } else {
                dot(graphics, x, y, size + 1, fade(OUTLINE, alpha));
                dot(graphics, x, y, size, fade(fill, alpha));
            }
        }
        if (over != null && !ControlMenus.isOpen(over.mark().tag().id())) {
            tell(graphics, over);
        }
    }

    // What the mark's card says, in one line on a plate beside it.
    private static void tell(GuiGraphics graphics, Drawn drawn) {
        Minecraft minecraft = Minecraft.getInstance();
        List<Sign> signs = line(drawn.mark().rows(), drawn.mark().tag().alarm());
        if (signs.isEmpty()) {
            return;
        }
        LookCardLayout.Laid laid = LookCardLayout.line(minecraft.font, signs, LINE_ROOM);
        int gap = DIAMOND + HOVER_GROW + 3 + Plates.PAD_X;
        int x = Math.round(drawn.x()) + gap;
        if (x + laid.width() + Plates.PAD_X > graphics.guiWidth()) {
            x = Math.round(drawn.x()) - gap - laid.width();
        }
        int y = Mth.clamp(Math.round(drawn.y()) - laid.height() / 2, Plates.PAD_Y,
            Math.max(Plates.PAD_Y, graphics.guiHeight() - laid.height() - Plates.PAD_Y));
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 50);
        HoverCard.draw(graphics, minecraft, laid, x, y);
        graphics.pose().popPose();
    }

    private static int fade(int color, float alpha) {
        int a = Math.round((color >>> 24) * alpha);
        return (a << 24) | (color & 0xFFFFFF);
    }

    // A diamond about (x, y) reaching r pixels each way, laid in rows.
    private static void diamond(GuiGraphics graphics, int x, int y, int r, int color) {
        for (int row = -r; row <= r; row++) {
            int half = r - Math.abs(row);
            graphics.fill(x - half, y + row, x + half + 1, y + row + 1, color);
        }
    }

    // A round dot about (x, y) of radius r, laid in rows.
    private static void dot(GuiGraphics graphics, int x, int y, int r, int color) {
        for (int row = -r; row <= r; row++) {
            int half = (int) Math.floor(Math.sqrt(r * r + r - row * row));
            graphics.fill(x - half, y + row, x + half + 1, y + row + 1, color);
        }
    }

    // A small triangle at the edge, pointing off the screen toward what it marks.
    private static void arrow(GuiGraphics graphics, int x, int y, Side side, int color, boolean hover) {
        int r = DIAMOND + 2 + (hover ? HOVER_GROW : 0);
        for (int step = 0; step <= r; step++) {
            int half = r - step;
            // Rows across the arrow, from its base to its tip, outlined by the plate's ink first.
            switch (side) {
                case LEFT -> graphics.fill(x - step, y - half - 1, x - step + 1, y + half + 2, OUTLINE);
                case RIGHT -> graphics.fill(x + step, y - half - 1, x + step + 1, y + half + 2, OUTLINE);
                case TOP -> graphics.fill(x - half - 1, y - step, x + half + 2, y - step + 1, OUTLINE);
                case BOTTOM -> graphics.fill(x - half - 1, y + step, x + half + 2, y + step + 1, OUTLINE);
            }
        }
        for (int step = 0; step < r; step++) {
            int half = r - 1 - step;
            switch (side) {
                case LEFT -> graphics.fill(x - step, y - half, x - step + 1, y + half + 1, color);
                case RIGHT -> graphics.fill(x + step, y - half, x + step + 1, y + half + 1, color);
                case TOP -> graphics.fill(x - half, y - step, x + half + 1, y - step + 1, color);
                case BOTTOM -> graphics.fill(x - half, y + step, x + half + 1, y + step + 1, color);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ words

    /**
     * A card's one line: what its first row says, then a little of the next, a value read off a bar or a word, so the
     * line still reads something; a card that warns leads with a warning sign.
     */
    static List<Sign> line(List<Row> rows, boolean alarm) {
        List<Sign> signs = new ArrayList<>();
        if (alarm) {
            signs.add(new Sign.Word("⚠ ", ColonyLookCard.WARN_COLOR));
        }
        if (rows.isEmpty()) {
            return signs;
        }
        signs.addAll(signs(rows.getFirst()));
        for (Row row : rows.subList(1, rows.size())) {
            List<Sign> next = switch (row) {
                case Row.Text text -> List.of(new Sign.Word(text.text(), text.color()));
                case Row.Signs words -> words.signs();
                case Row.Bar bar -> List.of(new Sign.Word(percent(bar.fill()), ColonyLookCard.TEXT_COLOR));
                case Row.Gauge gauge -> List.of(new Sign.Word(percent(gauge.fill()), ColonyLookCard.TEXT_COLOR));
                case Row.Goods goods -> List.of();
                case Row.Grid grid -> List.of();
            };
            if (!next.isEmpty()) {
                signs.add(new Sign.Word(" · ", ColonyLookCard.NOTE_COLOR));
                signs.addAll(next);
                break;
            }
        }
        return signs;
    }

    private static List<Sign> signs(Row row) {
        return switch (row) {
            case Row.Text text -> List.of(new Sign.Word(text.text(), text.color()));
            case Row.Signs words -> words.signs();
            default -> List.of();
        };
    }

    private static String percent(float fill) {
        return Math.round(Mth.clamp(fill, 0, 1) * 100) + "%";
    }
}

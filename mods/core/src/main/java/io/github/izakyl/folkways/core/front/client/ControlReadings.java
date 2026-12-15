package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.izakyl.folkways.core.front.api.ui.Signs.Sign;
import io.github.izakyl.folkways.core.front.client.ColonyLookCard.Row;
import io.github.izakyl.folkways.core.front.client.ReadingLayout.Placed;
import io.github.izakyl.folkways.core.front.client.ReadingLayout.Tier;
import io.github.izakyl.folkways.core.front.client.ReadingLayout.Unit;
import io.github.izakyl.folkways.core.front.engine.net.Placards;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The readings the view from above wears in control mode, laid out together by {@link ReadingLayout} and drawn over
 * the world: a dot far off, a line nearer, the whole card near or pinned; a building's or a ship's folded into one
 * card until it is opened; dimmed beside a selected facility; and marked at the screen's edge when off it. A click
 * is found in the layout of the frame last drawn, moved with the camera since, so it lands on what was seen.
 */
public final class ControlReadings {
    /** How many readings a frame looks again at what stands between them and the camera, and what is behind them. */
    private static final int LOOKS_PER_FRAME = 24;
    /** How wide a reading's one line runs, in the font's pixels. */
    private static final int LINE_ROOM = 140;
    /** A dot's side, in the font's pixels. */
    private static final int DOT = 4;
    /** How faint a dimmed reading is. */
    private static final float DIM = 0.6F;
    /** How far in front of the camera an edge marker is drawn, in blocks; any distance draws it the same. */
    private static final float EDGE_DEPTH = 8.0F;
    private static final int GROUP_COLOR = 0xFFE8D8A8;
    private static final String KEY = "folkways.cards.";

    /** What a queued card is a reading of: its facility, the building or ship it stands in, and whether it warns. */
    public record Tag(UUID id, Optional<Placards.Group> group, boolean alarm) {
    }

    record Queued(Vec3 anchor, List<Row> rows, float scale, Tag tag) {
    }

    /** What a click from above lands on among the readings. */
    public sealed interface Hit {
        record Facility(UUID id) implements Hit {
        }

        record Group(UUID id) implements Hit {
        }

        record Edge(UUID id, Vec3 at) implements Hit {
        }
    }

    // What was drawn where: its point in the world and its rectangle about that point as it showed, in GUI pixels.
    private record Drawn(Hit hit, Vec3 point, float left, float top, float right, float bottom, Shown shown) {
    }

    /**
     * A card the last frame drew: what a click on it reaches, how much of it showed ({@code dot}, {@code line} or
     * {@code full}), how many more it stands for, whether it was dimmed, and where it stood in GUI pixels.
     */
    public record Shown(Hit hit, String tier, int members, int more, boolean dimmed, float left, float top,
            float right, float bottom) {
    }

    // What stands between a reading and the camera, and the ink it wants over what is behind it, as last looked at.
    private record Look(boolean hidden, CardBackdrop.Ink ink, long frame) {
    }

    private static final Set<UUID> PINNED = new LinkedHashSet<>();
    private static final Set<UUID> UNFOLDED = new HashSet<>();
    private static Set<UUID> selected = Set.of();
    private static Optional<UUID> docked = Optional.empty();
    private static final Map<UUID, Look> LOOKS = new HashMap<>();
    private static final List<Drawn> DRAWN = new ArrayList<>();
    /** The facilities whose readings were queued last frame, which an edge marker can stand for. */
    private static Set<UUID> read = Set.of();
    private static float[] plane;
    private static long frame;

    private ControlReadings() {
    }

    // ------------------------------------------------------------------------------------------ what is chosen

    /** The facilities selected from above, and the one whose card the dock shows, which its reading gives way to. */
    public static void selected(Set<UUID> facilities, Optional<UUID> shown) {
        selected = Set.copyOf(facilities);
        docked = shown;
    }

    public static boolean pinned(UUID facility) {
        return PINNED.contains(facility);
    }

    /** Pins a facility's reading open, whole and ahead of the others, or lets it go. */
    public static void pin(UUID facility, boolean pinned) {
        if (pinned) {
            PINNED.add(facility);
        } else {
            PINNED.remove(facility);
        }
    }

    /** Whether a building's or ship's readings show each on its own rather than folded. */
    static boolean unfolded(UUID group) {
        return UNFOLDED.contains(group);
    }

    // ------------------------------------------------------------------------------------------------ clicks

    /** What of the readings drawn last frame is at this point of the screen, as the camera stands now. */
    public static Optional<Hit> at(double x, double y) {
        Minecraft minecraft = Minecraft.getInstance();
        if (plane == null || DRAWN.isEmpty()) {
            return Optional.empty();
        }
        Camera view = minecraft.gameRenderer.getMainCamera();
        Quaternionf toView = new Quaternionf(view.rotation()).conjugate();
        Vec3 camera = view.getPosition();
        float pixelsX = minecraft.getWindow().getGuiScaledWidth() / (plane[2] - plane[0]);
        float pixelsY = minecraft.getWindow().getGuiScaledHeight() / (plane[3] - plane[1]);
        // The last drawn is on top.
        for (int index = DRAWN.size() - 1; index >= 0; index--) {
            Drawn drawn = DRAWN.get(index);
            Vector3f point = toView.transform(drawn.point().subtract(camera).toVector3f());
            float depth = -point.z();
            if (depth <= 0) {
                continue;
            }
            float px = (point.x() / depth - plane[0]) * pixelsX;
            float py = (plane[3] - point.y() / depth) * pixelsY;
            if (px + drawn.left() <= x && x < px + drawn.right() && py + drawn.top() <= y && y < py + drawn.bottom()) {
                return Optional.of(drawn.hit());
            }
        }
        return Optional.empty();
    }

    /**
     * Does what a click on a group's card or an edge marker does: opens or folds the group, or brings the camera to
     * what the marker points at. False when the click is not on one, for a reading's own click selects its facility.
     */
    public static boolean press(double x, double y) {
        Optional<Hit> hit = at(x, y);
        if (hit.isEmpty()) {
            return false;
        }
        switch (hit.get()) {
            case Hit.Group group -> {
                if (!UNFOLDED.remove(group.id())) {
                    UNFOLDED.add(group.id());
                }
                return true;
            }
            case Hit.Edge edge -> {
                Overhead.lookAt(edge.at());
                return true;
            }
            case Hit.Facility facility -> {
                return false;
            }
        }
    }

    /** The cards the last frame drew, in drawing order, for what checks them. */
    public static List<Shown> shown() {
        return DRAWN.stream().map(Drawn::shown).toList();
    }

    static void none() {
        DRAWN.clear();
        LOOKS.clear();
        read = Set.of();
    }

    /**
     * Whether the dock's facility card gives way to its reading's edge marker while the facility is off the screen:
     * in control mode, for a facility whose reading was queued.
     */
    static boolean marksDocked() {
        return ColonyHighlightState.controlling() && docked.filter(read::contains).isPresent();
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /**
     * Lays out and draws this frame's readings, keeping off what is {@code taken}, in GUI pixels; returns where they
     * stand, which the world's other cards keep off. The pose is already moved to the camera.
     */
    static List<ScreenRectangle> flush(Minecraft minecraft, PoseStack poseStack, MultiBufferSource.BufferSource buffers,
            Vec3 camera, float[] screen, List<ScreenRectangle> taken, List<Queued> queued) {
        DRAWN.clear();
        plane = screen;
        frame++;
        Set<UUID> queuedIds = new HashSet<>();
        queued.forEach(card -> queuedIds.add(card.tag().id()));
        read = queuedIds;
        if (queued.isEmpty()) {
            LOOKS.clear();
            return List.of();
        }
        Camera view = minecraft.gameRenderer.getMainCamera();
        Quaternionf toView = new Quaternionf(view.rotation()).conjugate();
        int width = minecraft.getWindow().getGuiScaledWidth();
        int height = minecraft.getWindow().getGuiScaledHeight();
        float pixelsX = width / (screen[2] - screen[0]);
        float pixelsY = height / (screen[3] - screen[1]);
        boolean dockStands = CardDock.DOCK.standing().isPresent();
        Look[] looked = looks(minecraft.level, view, queued);

        // Where each reading's anchor shows, and how many pixels of the screen one of its card's takes there.
        List<ReadingLayout.Entry> entries = new ArrayList<>();
        Map<UUID, Queued> byId = new HashMap<>();
        Map<UUID, Float> pixels = new HashMap<>();
        float typical = 0;
        int counted = 0;
        for (int index = 0; index < queued.size(); index++) {
            Queued card = queued.get(index);
            Tag tag = card.tag();
            boolean chosen = selected.contains(tag.id());
            // The dock shows the selected facility's whole card, standing where its reading would.
            if (dockStands && docked.filter(tag.id()::equals).isPresent()) {
                continue;
            }
            boolean pinned = PINNED.contains(tag.id());
            if (looked[index].hidden() && !tag.alarm() && !chosen && !pinned) {
                continue;
            }
            Vector3f point = toView.transform(card.anchor().subtract(camera).toVector3f());
            float depth = -point.z();
            float x;
            float y;
            boolean onScreen;
            if (depth > 0) {
                x = (point.x() / depth - screen[0]) * pixelsX;
                y = (screen[3] - point.y() / depth) * pixelsY;
                onScreen = x >= 0 && x <= width && y >= 0 && y <= height;
                float each = card.scale() / depth * pixelsX;
                pixels.put(tag.id(), each);
                if (onScreen) {
                    typical += each;
                    counted++;
                }
            } else {
                // Behind the camera: toward the side it is on, far past the edge.
                x = width / 2.0F + point.x() * width;
                y = height / 2.0F - point.y() * height;
                onScreen = false;
            }
            entries.add(new ReadingLayout.Entry(tag.id(), tag.group().map(Placards.Group::id), x, y, onScreen,
                Math.sqrt(card.anchor().distanceToSqr(camera)), tag.alarm(), chosen, pinned));
            byId.put(tag.id(), card);
        }
        // An edge marker is as big as the readings on the screen, or, with none there, as one far off from above is.
        float fallback = counted > 0 ? typical / counted : ColonyHighlightState.SCALE_PER_BLOCK * pixelsX;
        Map<UUID, String> groups = new HashMap<>();
        queued.forEach(card -> card.tag().group().ifPresent(group -> groups.put(group.id(), group.name().getString())));

        Font font = minecraft.font;
        Map<String, LookCardLayout.Laid> laids = new HashMap<>();
        ReadingLayout.Measure measure = (unit, tier, more) -> {
            LookCardLayout.Laid laid = laid(font, laids, unit, tier, more, byId, groups);
            float each = pixels.getOrDefault(unit.lead().id(), fallback);
            if (unit instanceof Unit.Edge) {
                each = fallback;
            }
            return new ReadingLayout.Size((laid.width() + 2 * WorldCards.PAD_X) * each,
                (laid.height() + 2 * WorldCards.PAD_Y) * each);
        };
        List<ReadingLayout.Rect> avoid = taken.stream().map(rect -> new ReadingLayout.Rect(rect.left(), rect.top(),
            rect.right(), rect.bottom())).toList();
        List<Placed> placed = ReadingLayout.lay(entries, !selected.isEmpty(), UNFOLDED, avoid, width, height, measure,
            ReadingLayout.Rules.DEFAULT);

        List<ScreenRectangle> shown = new ArrayList<>();
        Quaternionf toWorld = new Quaternionf(view.rotation());
        for (Placed each : placed) {
            Unit unit = each.unit();
            UUID lead = unit.lead().id();
            LookCardLayout.Laid laid = laid(font, laids, unit, each.tier(), each.more(), byId, groups);
            ReadingLayout.Rect rect = each.rect();
            float scalePx = pixels.getOrDefault(lead, fallback);
            if (unit instanceof Unit.Edge) {
                scalePx = fallback;
            }
            // Stand the card's text so its plate fills the rectangle laid for it, at the anchor's depth or, for a
            // marker, at a depth of its own.
            float wantedWidth = (laid.width() + 2 * WorldCards.PAD_X) * scalePx;
            float wantedHeight = (laid.height() + 2 * WorldCards.PAD_Y) * scalePx;
            float centreX = (rect.left() + rect.right()) / 2;
            float footY = rect.top() + wantedHeight - WorldCards.PAD_Y * scalePx;
            Vector3f anchorView = byId.containsKey(lead) && !(unit instanceof Unit.Edge)
                ? toView.transform(byId.get(lead).anchor().subtract(camera).toVector3f()) : null;
            float depth = anchorView != null && -anchorView.z() > 0 ? -anchorView.z() : EDGE_DEPTH;
            float vx = centreX / pixelsX + screen[0];
            float vy = screen[3] - footY / pixelsY;
            Vector3f world = toWorld.transform(new Vector3f(vx * depth, vy * depth, -depth));
            Vec3 point = camera.add(world.x(), world.y(), world.z());
            float scale = scalePx * depth / pixelsX;
            float fade = each.dimmed() ? DIM : 1.0F;
            Look look = LOOKS.getOrDefault(lead, new Look(false, null, 0));
            CardBackdrop.Ink ink = look.ink() != null ? look.ink()
                : CardBackdrop.ink(0.0D, minecraft.options.getBackgroundOpacity(WorldCards.Look.INFO
                    .backgroundOpacity()), WorldCards.Look.INFO.bodyColor());
            WorldCards.drawInFront(minecraft, poseStack, buffers, buffers, point, laid, scale, WorldCards.Look.INFO,
                ink, fade);
            ScreenRectangle drawn = new ScreenRectangle(Math.round(rect.left()), Math.round(rect.top()),
                Math.round(wantedWidth), Math.round(wantedHeight));
            shown.add(drawn);
            Hit hit = switch (unit) {
                case Unit.Single single -> new Hit.Facility(single.entry().id());
                case Unit.Folded folded -> new Hit.Group(folded.group());
                case Unit.Header header -> new Hit.Group(header.group());
                case Unit.Edge edge -> new Hit.Edge(lead, byId.get(lead).anchor());
            };
            DRAWN.add(new Drawn(hit, point, rect.left() - centreX, rect.top() - footY, rect.left() + wantedWidth
                - centreX, rect.top() + wantedHeight - footY, new Shown(hit,
                    each.tier().name().toLowerCase(java.util.Locale.ROOT), unit.entries().size(), each.more(),
                    each.dimmed(), rect.left(), rect.top(), rect.left() + wantedWidth, rect.top() + wantedHeight)));
        }
        LOOKS.keySet().retainAll(queuedIds);
        return shown;
    }

    /**
     * What stands between each reading's anchor and the camera, and the ink it wants for what is behind it: looked at
     * afresh for at most {@link #LOOKS_PER_FRAME} readings a frame, those looked at longest ago first, and otherwise
     * as last seen, so a crowded colony costs no more rays a frame than a small one.
     */
    private static Look[] looks(ClientLevel level, Camera view, List<Queued> queued) {
        Look[] looks = new Look[queued.size()];
        List<Integer> stale = new ArrayList<>();
        for (int index = 0; index < queued.size(); index++) {
            Look look = LOOKS.get(queued.get(index).tag().id());
            looks[index] = look;
            if (look == null || look.frame() < frame) {
                stale.add(index);
            }
        }
        stale.sort(java.util.Comparator.comparingLong(index -> looks[index] == null ? -1 : looks[index].frame()));
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 camera = view.getPosition();
        for (int at = 0; at < stale.size(); at++) {
            int index = stale.get(at);
            Look was = looks[index];
            if (was != null && at >= LOOKS_PER_FRAME) {
                continue;
            }
            Queued card = queued.get(index);
            BlockHitResult hit = level.clip(new ClipContext(camera, card.anchor(), ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
            boolean hidden = hit.getType() == HitResult.Type.BLOCK
                && camera.distanceToSqr(hit.getLocation()) < camera.distanceToSqr(card.anchor()) - 0.01D;
            double backdrop = CardBackdrop.luminance(minecraft, camera, card.anchor());
            float opacity = minecraft.options.getBackgroundOpacity(WorldCards.Look.INFO.backgroundOpacity());
            CardBackdrop.Ink wanted = CardBackdrop.ink(backdrop, opacity, WorldCards.Look.INFO.bodyColor());
            CardBackdrop.Ink ink = was == null || was.ink() == null ? wanted : new CardBackdrop.Ink(
                Mth.lerp(WorldCards.INK_EASE, was.ink().backgroundOpacity(), wanted.backgroundOpacity()),
                CardBackdrop.grey(Math.round(Mth.lerp(WorldCards.INK_EASE, was.ink().bodyColor() & 0xFF,
                    wanted.bodyColor() & 0xFF))));
            looks[index] = new Look(hidden, ink, frame);
            LOOKS.put(card.tag().id(), looks[index]);
        }
        return looks;
    }

    // ------------------------------------------------------------------------------------------------ cards

    private static LookCardLayout.Laid laid(Font font, Map<String, LookCardLayout.Laid> laids, Unit unit, Tier tier,
            int more, Map<UUID, Queued> byId, Map<UUID, String> groups) {
        String key = unit.getClass().getSimpleName() + unit.lead().id() + unit.entries().size() + tier + more;
        return laids.computeIfAbsent(key, ignored -> card(font, unit, tier, more, byId, groups));
    }

    /** What a unit's card says at a tier. */
    static LookCardLayout.Laid card(Font font, Unit unit, Tier tier, int more, Map<UUID, Queued> byId,
            Map<UUID, String> groups) {
        List<Row> rows = byId.containsKey(unit.lead().id()) ? byId.get(unit.lead().id()).rows() : List.of();
        return switch (unit) {
            case Unit.Single single -> switch (tier) {
                case FULL -> {
                    List<Row> all = new ArrayList<>(rows);
                    if (more > 0) {
                        all.add(new Row.Text(more(more), ColonyLookCard.TEXT_COLOR));
                    }
                    yield LookCardLayout.of(font, all);
                }
                case LINE -> LookCardLayout.line(font, withMore(line(rows, single.entry().alarm()), more), LINE_ROOM);
                case DOT -> dot(font, single.entry().alarm(), more > 0 ? more(more) : "");
            };
            case Unit.Folded folded -> {
                String name = groups.getOrDefault(folded.group(), "");
                if (tier == Tier.DOT) {
                    yield dot(font, folded.alarm(), Integer.toString(folded.entries().size() + more));
                }
                List<Sign> signs = new ArrayList<>();
                signs.add(new Sign.Word("+ " + name, GROUP_COLOR));
                signs.add(new Sign.Word(" · " + Component.translatable(KEY + "group.count",
                    folded.entries().size()).getString(), ColonyLookCard.TEXT_COLOR));
                if (folded.alarm()) {
                    signs.add(new Sign.Word(" · ⚠" + folded.alarms(), ColonyLookCard.WARN_COLOR));
                }
                yield LookCardLayout.line(font, withMore(signs, more), LINE_ROOM);
            }
            case Unit.Header header -> {
                List<Sign> signs = new ArrayList<>();
                signs.add(new Sign.Word("- " + groups.getOrDefault(header.group(), ""), GROUP_COLOR));
                yield LookCardLayout.line(font, signs, LINE_ROOM);
            }
            case Unit.Edge edge -> {
                String arrow = switch (edge.side()) {
                    case LEFT -> "◀";
                    case TOP -> "▲";
                    case RIGHT -> "▶";
                    case BOTTOM -> "▼";
                };
                int color = edge.alarm() ? ColonyLookCard.WARN_COLOR : ColonyLookCard.TITLE_COLOR;
                List<Sign> signs = new ArrayList<>();
                signs.add(new Sign.Word(arrow, color));
                int count = edge.entries().size() + more;
                if (tier != Tier.DOT) {
                    signs.add(new Sign.Word(" " + title(rows), color));
                    if (count > 1) {
                        signs.add(new Sign.Word(" " + more(count - 1), ColonyLookCard.TEXT_COLOR));
                    }
                } else if (count > 1) {
                    signs.add(new Sign.Word(" " + count, ColonyLookCard.TEXT_COLOR));
                }
                yield LookCardLayout.line(font, signs, LINE_ROOM);
            }
        };
    }

    /**
     * A card's one line: what its first row says, then a little of the next, a value read off a bar or a word, so the
     * line still reads something; a reading that warns leads with a warning sign.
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
                signs.add(new Sign.Word(" · ", ColonyLookCard.TEXT_COLOR));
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

    /** What a card's first row says in words, for a marker. */
    private static String title(List<Row> rows) {
        if (rows.isEmpty()) {
            return "";
        }
        StringBuilder words = new StringBuilder();
        for (Sign sign : signs(rows.getFirst())) {
            if (sign instanceof Sign.Word word) {
                words.append(word.text());
            }
        }
        return words.toString().strip();
    }

    private static List<Sign> withMore(List<Sign> signs, int more) {
        if (more <= 0) {
            return signs;
        }
        List<Sign> with = new ArrayList<>(signs);
        with.add(new Sign.Word(" " + more(more), ColonyLookCard.TEXT_COLOR));
        return with;
    }

    private static String more(int more) {
        return Component.translatable(KEY + "more", more).getString();
    }

    private static String percent(float fill) {
        return Math.round(Mth.clamp(fill, 0, 1) * 100) + "%";
    }

    // A small square, red when it warns, and a word beside it when there is one.
    private static LookCardLayout.Laid dot(Font font, boolean alarm, String beside) {
        int color = alarm ? ColonyLookCard.WARN_COLOR : ColonyLookCard.TITLE_COLOR;
        List<LookCardLayout.Piece> pieces = new ArrayList<>();
        int height = Math.max(DOT, beside.isEmpty() ? 0 : font.lineHeight - 1);
        int top = (height - DOT) / 2;
        pieces.add(new LookCardLayout.Piece.Fill(0, top, DOT, top + DOT, color));
        int width = DOT;
        if (!beside.isEmpty()) {
            pieces.add(new LookCardLayout.Piece.Text(DOT + 2, 0, beside, ColonyLookCard.TEXT_COLOR));
            width += 2 + font.width(beside);
        }
        return new LookCardLayout.Laid(width, height, List.copyOf(pieces));
    }
}

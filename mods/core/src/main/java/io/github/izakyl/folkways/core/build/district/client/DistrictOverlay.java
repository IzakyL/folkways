package io.github.izakyl.folkways.core.build.district.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.build.district.SurfaceAtlas;
import io.github.izakyl.folkways.core.front.api.ui.ModeOverlays;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.client.Lens;
import io.github.izakyl.folkways.core.front.client.Overhead;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The colony's districts on the ground while the view from above shows them, kept light: each district is a thin line
 * round its edge in its layer's colour and each lot a faint line round it, laid on the ground and hidden by whatever
 * stands in front of it. Only what asks to be seen is tinted: the district picked, faintly, and in red what cannot be
 * planned or built. What the tool is drawing is tinted white (red where it erases) inside its outline, and over it
 * what the server would plan: roads, lots with the way each faces and what it is for, and the crossings and cells in
 * the way in red. Ground that is not ready is marked over the canopy: warning red under the brush,
 * and quiet cause-coloured squares around the brush. Ready ground is left as it is.
 */
final class DistrictOverlay {

    private static final double RANGE = 256.0D;
    private static final double SLAB_HIGH = 0.01D;
    private static final double LINE_HEIGHT = 0.01D;
    /** How strongly the cells a stroke has laid are tinted while it is drawn: enough to see, faint enough to see through. */
    private static final float STROKE_TINT = 0.16F;
    /** How strongly the district picked is tinted. */
    private static final float PICKED_TINT = 0.07F;
    private static final float[] WHITE = {0.95F, 0.95F, 0.95F};
    private static final float[] RED = {0.90F, 0.27F, 0.22F};
    private static final float[] WARNING = {1.0F, 0.29F, 0.22F};
    private static final int WARNING_TEXT = 0xFFFF8876;
    private static final float[] ROAD = {0.62F, 0.60F, 0.55F};
    private static final float[] CONNECTION = {0.98F, 0.74F, 0.30F};
    private static final int BED = 0x80000000;
    private static final int LABEL = 0xFFF0EEE6;
    private static final int QUIET = 0xFFA0A0A0;

    private static Level curvatureLevel;
    private static Set<SurfaceCell> curvatureBrush = Set.of();
    private static Set<SurfaceCell> curvatureExcluded = Set.of();

    private static Set<SurfaceCell> excluded(Level level, Set<SurfaceCell> brush) {
        if (level != curvatureLevel || !brush.equals(curvatureBrush)) {
            curvatureLevel = level;
            curvatureBrush = Set.copyOf(brush);
            // Ordinary ground is planned as its floor, with nothing left out for its curvature; working the whole
            // atlas out again for every frame of a long stroke would stall the picture besides.
            curvatureExcluded = SurfaceAtlas.groundFloor(brush).isPresent() ? Set.of()
                : SurfaceAtlas.build(level, brush).excluded();
        }
        return curvatureExcluded;
    }

    private DistrictOverlay() {
    }

    /** The colour a lot in that state is drawn in, here and in the card's list. */
    static int stateColor(String state) {
        return switch (state) {
            case "built" -> 0x6BA88A;
            case "filed" -> 0x6E9BD1;
            case "printing" -> 0x5CC8C8;
            case "waiting_street" -> 0xFABC4C;
            case "occupied" -> 0x9A9A9A;
            case "unsuitable", "unreachable", "pattern_does_not_fit" -> 0xE0563F;
            case "no_role" -> 0x6A6A6A;
            default -> 0xF0EEE6;
        };
    }

    private static int layerColor(DistrictData.Layer layer) {
        return switch (layer) {
            case BASE -> 0x6BA88A;
            case RIGHT_OF_WAY -> 0xFABC4C;
            case GROUNDWORK -> 0xC9A06A;
        };
    }

    private static float[] rgb(int color) {
        return new float[]{((color >> 16) & 255) / 255.0F, ((color >> 8) & 255) / 255.0F, (color & 255) / 255.0F};
    }

    /** A layer's colour lifted toward white, so a thin line of it still reads on grass, sand or snow, and at night. */
    private static float[] edge(int color) {
        float[] rgb = rgb(color);
        return new float[]{0.45F + rgb[0] * 0.55F, 0.45F + rgb[1] * 0.55F, 0.45F + rgb[2] * 0.55F};
    }

    static boolean shown() {
        // Shown in every mode from above, faded outside building as the other layers are.
        return Overhead.activeScreen() && Lens.shows(DistrictTool.ID);
    }

    private static boolean toolActive() {
        return OverheadTools.selected().map(tool -> tool.id().equals(DistrictTool.ID)).orElse(false);
    }

    // ------------------------------------------------------------------------------------------------ the ground

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Level level = minecraft.level;
        boolean tool = shown() && toolActive() && ClientDistricts.building();
        if (level == null || !shown() && !tool) {
            return;
        }
        DistrictTool drawing = DistrictTool.TOOL;
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        Ground ground = new Ground(level, camera, Set.of());
        Set<SurfaceCell> drawn = tool ? drawing.drawn() : Set.of();
        Set<UUID> previewed = tool ? drawing.previewed() : Set.of();
        Optional<UUID> selected = tool ? drawing.selected() : Optional.empty();
        Optional<DistrictTool.Preview> preview = tool ? drawing.preview() : Optional.empty();

        Set<Long> refused = new HashSet<>();
        if (tool && drawing.warnsGround()) {
            drawing.brushColumns().stream().filter(cell -> ClientGround.flaw(cell).isPresent()).forEach(refused::add);
            drawn.stream().map(cell -> Cells.of(cell.x(), cell.z()))
                .filter(cell -> ClientGround.flaw(cell).isPresent()).forEach(refused::add);
        }

        boolean brushRefused = tool && drawing.brushColumns().stream().anyMatch(refused::contains);

        // Fills are kept to what asks to be seen: what is being drawn, the district picked, and what is wrong. A
        // district that stands is its outline alone, so what is built on it shows as it is.
        VertexConsumer fills = ModeOverlays.vertices(buffers.getBuffer(RenderType.debugFilledBox()),
            OverheadTools.BUILD);
        if (shown()) {
            for (DistrictData.Plan plan : ClientDistricts.near()) {
                if (plan.id().filter(previewed::contains).isPresent()) {
                    continue;
                }
                boolean picked = plan.id().equals(selected);
                if (picked) {
                    float[] tint = rgb(layerColor(plan.layer()));
                    for (SurfaceCell cell : plan.surfaces()) {
                        if (!plan.excluded().contains(cell)) {
                            surfaceFill(pose, fills, cell, tint, PICKED_TINT);
                        }
                    }
                    roads(ground.with(plan), pose, fills, plan, 0.22F);
                }
                for (SurfaceCell cell : plan.excluded()) {
                    surfaceFill(pose, fills, cell, RED, 0.18F);
                }
                for (DistrictData.Lot lot : plan.lots()) {
                    boolean flagged = DistrictCard.highlights(plan) && lot.state().equals("unreachable");
                    if (flagged || troubled(lot.state())) {
                        lotFill(ground.with(plan), pose, fills, lot, RED, flagged ? 0.40F : 0.16F);
                    }
                }
                crossings(ground.with(plan), pose, fills, plan, 0.45F);
            }
        }
        if (tool) {
            float[] tint = drawing.drawingErase() ? RED : WHITE;
            Set<SurfaceCell> excluded = excluded(level, drawn);
            for (SurfaceCell cell : drawn) {
                boolean out = excluded.contains(cell);
                surfaceFill(pose, fills, cell, out ? RED : tint, out ? 0.30F : STROKE_TINT);
            }
            preview.ifPresent(seen -> {
                for (DistrictData.Plan plan : seen.plans()) {
                    roads(ground.with(plan), pose, fills, plan, 0.35F);
                    crossings(ground.with(plan), pose, fills, plan, 0.5F);
                    for (SurfaceCell cell : plan.excluded()) {
                        surfaceFill(pose, fills, cell, RED, 0.35F);
                    }
                }
                for (long cell : seen.conflicts()) {
                    drawn.stream().filter(surface -> surface.x() == Cells.x(cell)
                        && surface.z() == Cells.z(cell)).forEach(surface -> surfaceFill(pose, fills, surface, RED, 0.45F));
                }
            });
        }
        if (tool) {
            groundMarks(ground, pose, fills, drawing, refused, true);
        }
        for (long cell : refused) {
            topMark(ground, pose, fills, cell, WARNING, 0.55F, 0.04D, true);
        }
        buffers.endBatch(RenderType.debugFilledBox());

        VertexConsumer lines = ModeOverlays.vertices(buffers.getBuffer(RenderType.lines()), OverheadTools.BUILD);
        if (shown()) {
            for (DistrictData.Plan plan : ClientDistricts.near()) {
                if (plan.id().filter(previewed::contains).isPresent()) {
                    continue;
                }
                boolean picked = plan.id().equals(selected);
                outline(pose, lines, plan.surfaces(), true, picked ? WHITE : edge(layerColor(plan.layer())),
                    picked ? 1.0F : 0.9F);
                outline(pose, lines, plan.excluded(), true, RED, 0.8F);
                for (DistrictData.Lot lot : plan.lots()) {
                    // Each lot a faint line round it, brighter where something is wrong with it or it is picked.
                    float alpha = picked ? 0.8F : troubled(lot.state()) ? 0.7F : 0.3F;
                    lot(ground.with(plan), pose, lines, lot, rgb(stateColor(lot.state())), alpha, picked);
                }
            }
        }
        if (tool) {
            outline(pose, lines, drawn, true, drawing.drawingErase() ? RED : WHITE, 1.0F);
            preview.ifPresent(seen -> seen.plans().forEach(plan ->
                plan.lots().forEach(lot -> lot(ground.with(plan), pose, lines, lot, WHITE, 0.9F, true))));
            cursor(pose, lines, drawing, brushRefused);
            groundMarks(ground, pose, lines, drawing, refused, false);
        }
        buffers.endBatch(RenderType.lines());
        VertexConsumer warnings = ModeOverlays.vertices(buffers.getBuffer(WarningLines.TYPE), OverheadTools.BUILD);
        for (long cell : refused) {
            topMark(ground, pose, warnings, cell, WARNING, 1.0F, 0.04D, false);
        }
        if (brushRefused) {
            cursor(pose, warnings, drawing, true);
        }
        buffers.endBatch(WarningLines.TYPE);
        pose.popPose();
    }

    /** Context around the brush stays quiet and in the colour of the cause; refused cells get their own pass. */
    private static void groundMarks(Ground ground, PoseStack pose, VertexConsumer vertices,
            DistrictTool tool, Set<Long> refused, boolean fill) {
        for (long cell : tool.inspected()) {
            if (refused.contains(cell)) {
                continue;
            }
            ClientGround.flaw(cell).ifPresent(flaw ->
                topMark(ground, pose, vertices, cell, edge(ClientGround.color(flaw)), fill ? 0.14F : 0.75F,
                    0.2D, fill));
        }
    }

    /** Draw over the top of the column, including the canopy, rather than on the hidden building floor. */
    private static void topMark(Ground ground, PoseStack pose, VertexConsumer vertices, long cell, float[] rgb,
            float alpha, double inset, boolean fill) {
        int x = Cells.x(cell);
        int z = Cells.z(cell);
        if (!ground.near(x + 0.5D, z + 0.5D)) {
            return;
        }
        double y = ground.highest(x, z);
        double a = x + inset;
        double b = x + 1 - inset;
        double c = z + inset;
        double d = z + 1 - inset;
        if (fill) {
            PoseStack.Pose last = pose.last();
            faceVertex(last, vertices, a, y, c, rgb, alpha);
            faceVertex(last, vertices, a, y, c, rgb, alpha);
            faceVertex(last, vertices, b, y, c, rgb, alpha);
            faceVertex(last, vertices, a, y, d, rgb, alpha);
            faceVertex(last, vertices, b, y, d, rgb, alpha);
            faceVertex(last, vertices, b, y, d, rgb, alpha);
        } else {
            segment(pose, vertices, new Vec3(a, y, c), new Vec3(b, y, c), rgb, alpha);
            segment(pose, vertices, new Vec3(b, y, c), new Vec3(b, y, d), rgb, alpha);
            segment(pose, vertices, new Vec3(b, y, d), new Vec3(a, y, d), rgb, alpha);
            segment(pose, vertices, new Vec3(a, y, d), new Vec3(a, y, c), rgb, alpha);
        }
    }

    private static final class WarningLines extends RenderType {
        static final RenderType TYPE = create("folkways_district_warning", DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.LINES, 1536, CompositeState.builder()
                .setShaderState(RENDERTYPE_LINES_SHADER)
                .setLineState(new LineStateShard(OptionalDouble.of(3.5D)))
                .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setWriteMaskState(COLOR_WRITE)
                .setCullState(NO_CULL)
                .createCompositeState(false));

        private WarningLines(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling,
                boolean sorted, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbling, sorted, setup, clear);
        }
    }

    /** A lot that cannot be built as it is. */
    private static boolean troubled(String state) {
        return switch (state) {
            case "unsuitable", "unreachable", "pattern_does_not_fit" -> true;
            default -> false;
        };
    }

    private static void lotFill(Ground ground, PoseStack pose, VertexConsumer fills, DistrictData.Lot lot,
            float[] rgb, float alpha) {
        if (!lot.anchors().isEmpty()) {
            for (SurfaceCell cell : lot.anchors()) {
                surfaceFill(pose, fills, cell, rgb, alpha);
            }
            return;
        }
        for (int x = lot.x(); x < lot.x() + lot.width(); x++) {
            for (int z = lot.z(); z < lot.z() + lot.depth(); z++) {
                ground.slab(pose, fills, x, z, rgb, alpha);
            }
        }
    }

    private static void roads(Ground ground, PoseStack pose, VertexConsumer fills, DistrictData.Plan plan,
            float alpha) {
        for (long cell : plan.streets()) {
            ground.slab(pose, fills, Cells.x(cell), Cells.z(cell), ROAD, alpha);
        }
        for (long cell : plan.connections()) {
            ground.slab(pose, fills, Cells.x(cell), Cells.z(cell), CONNECTION, alpha * 0.8F);
        }
    }

    private static void crossings(Ground ground, PoseStack pose, VertexConsumer fills, DistrictData.Plan plan,
            float alpha) {
        for (long cell : plan.crossings()) {
            ground.slab(pose, fills, Cells.x(cell), Cells.z(cell), RED, alpha);
        }
    }

    /** A lot's bounds, and a stroke from its middle out to the front it faces the street with. */
    private static void lot(Ground ground, PoseStack pose, VertexConsumer lines, DistrictData.Lot lot, float[] rgb,
            float alpha, boolean facing) {
        if (lot.normal() != Direction.UP && !lot.anchors().isEmpty()) {
            outline(pose, lines, lot.anchors(), true, rgb, alpha);
            return;
        }
        lotEdges(ground, pose, lines, lot, rgb, alpha);
        if (!facing || !ground.near(lot.centreX(), lot.centreZ())) {
            return;
        }
        Direction front = lot.facing();
        double cx = lot.centreX();
        double cz = lot.centreZ();
        double ex = cx + front.getStepX() * lot.width() / 2.0D;
        double ez = cz + front.getStepZ() * lot.depth() / 2.0D;
        double y = ground.top((int) Math.floor(cx), (int) Math.floor(cz)) + LINE_HEIGHT;
        double ey = ground.top((int) Math.floor(ex - front.getStepX() * 0.5D),
            (int) Math.floor(ez - front.getStepZ() * 0.5D)) + LINE_HEIGHT;
        segment(pose, lines, new Vec3(cx, y, cz), new Vec3(ex, ey, ez), CONNECTION, 1.0F);
        // The tip of the arrow, back from the front either side.
        Direction side = front.getClockWise();
        double back = 1.2D;
        for (int sign : new int[]{-1, 1}) {
            segment(pose, lines, new Vec3(ex, ey, ez), new Vec3(ex - front.getStepX() * back
                + side.getStepX() * sign * back, ey, ez - front.getStepZ() * back + side.getStepZ() * sign * back),
                CONNECTION, 1.0F);
        }
    }

    /** Only the perimeter of a rectangular lot has edges; its interior need not be visited each frame. */
    private static void lotEdges(Ground ground, PoseStack pose, VertexConsumer lines, DistrictData.Lot lot,
            float[] rgb, float alpha) {
        int lastX = lot.x() + lot.width() - 1;
        int lastZ = lot.z() + lot.depth() - 1;
        for (int x = lot.x(); x <= lastX; x++) {
            lotEdge(ground, pose, lines, x, lot.z(), Direction.NORTH, rgb, alpha);
            lotEdge(ground, pose, lines, x, lastZ, Direction.SOUTH, rgb, alpha);
        }
        for (int z = lot.z(); z <= lastZ; z++) {
            lotEdge(ground, pose, lines, lot.x(), z, Direction.WEST, rgb, alpha);
            lotEdge(ground, pose, lines, lastX, z, Direction.EAST, rgb, alpha);
        }
    }

    private static void lotEdge(Ground ground, PoseStack pose, VertexConsumer lines, int x, int z, Direction side,
            float[] rgb, float alpha) {
        if (!ground.near(x, z)) {
            return;
        }
        double y = ground.top(x, z) + LINE_HEIGHT;
        axisSegment(pose.last(), lines, x + Math.max(0, side.getStepX()), y, z + Math.max(0, side.getStepZ()),
            side.getAxis() == Direction.Axis.Z ? 1 : 0, 0, side.getAxis() == Direction.Axis.X ? 1 : 0, rgb, alpha);
    }

    /** Where the next click lands: the brush's disc, or the next stretch of the line. */
    private static void cursor(PoseStack pose, VertexConsumer lines, DistrictTool tool, boolean warning) {
        var hovered = tool.hovered();
        var kind = tool.kind();
        if (hovered.isEmpty() || kind.isEmpty()) {
            return;
        }
        Set<SurfaceCell> next = new HashSet<>();
        if (kind.get().drawnAsLine() && !tool.points().isEmpty()) {
            next.addAll(Cells.surfaceLine(List.of(tool.points().getLast(), hovered.get()), tool.width()));
        } else {
            Cells.surfaceBrush(next, hovered.get(), kind.get().drawnAsLine() ? tool.width() : tool.brush());
        }
        outline(pose, lines, next, false, warning ? WARNING : tool.erasing() ? RED : WHITE, warning ? 1.0F : 0.9F);
    }

    private static Vec3[] corners(SurfaceCell cell) {
        var face = cell.face();
        Vec3 center = Vec3.atCenterOf(cell.block()).add(face.getStepX() * 0.51D,
            face.getStepY() * 0.51D, face.getStepZ() * 0.51D);
        Vec3 a = face.getAxis() == Direction.Axis.X ? new Vec3(0, 0, 0.5D) : new Vec3(0.5D, 0, 0);
        Vec3 b = face.getAxis() == Direction.Axis.Y ? new Vec3(0, 0, 0.5D) : new Vec3(0, 0.5D, 0);
        return new Vec3[]{center.subtract(a).subtract(b), center.add(a).subtract(b),
            center.subtract(a).add(b), center.add(a).add(b)};
    }

    private static void surfaceFill(PoseStack pose, VertexConsumer fills, SurfaceCell cell, float[] rgb, float alpha) {
        face(pose.last(), fills, cell, rgb, alpha, 0);
    }

    /**
     * The outline of a set of surface cells: each side of a cell with no cell of the set across it, so a district
     * reads as one line round it rather than a net over the ground. Large sets are kept worked out while they stay
     * the same set at the same size, as {@link #top} keeps their floors.
     */
    private static void outline(PoseStack pose, VertexConsumer lines, Set<SurfaceCell> cells, boolean kept,
            float[] rgb, float alpha) {
        if (cells.isEmpty()) {
            return;
        }
        float[] edges = kept ? keptOutline(cells) : outline(cells);
        PoseStack.Pose last = pose.last();
        for (int i = 0; i < edges.length; i += 6) {
            float dx = edges[i + 3] - edges[i];
            float dy = edges[i + 4] - edges[i + 1];
            float dz = edges[i + 5] - edges[i + 2];
            float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            lines.addVertex(last, edges[i], edges[i + 1], edges[i + 2]).setColor(rgb[0], rgb[1], rgb[2], alpha)
                .setNormal(last, dx / length, dy / length, dz / length);
            lines.addVertex(last, edges[i + 3], edges[i + 4], edges[i + 5]).setColor(rgb[0], rgb[1], rgb[2], alpha)
                .setNormal(last, dx / length, dy / length, dz / length);
        }
    }

    private record Outline(int size, float[] edges) {
    }

    private static final java.util.Map<Set<SurfaceCell>, Outline> OUTLINES = new java.util.IdentityHashMap<>();

    private static float[] keptOutline(Set<SurfaceCell> cells) {
        Outline kept = OUTLINES.get(cells);
        if (kept != null && kept.size() == cells.size()) {
            return kept.edges();
        }
        if (OUTLINES.size() > 64) {
            OUTLINES.clear();
        }
        float[] edges = outline(cells);
        OUTLINES.put(cells, new Outline(cells.size(), edges));
        return edges;
    }

    private static final int[][] SIDES = {{0, 1}, {1, 3}, {3, 2}, {2, 0}};

    private static float[] outline(Set<SurfaceCell> cells) {
        java.util.List<Vec3> ends = new ArrayList<>();
        for (SurfaceCell cell : cells) {
            Vec3[] corners = corners(cell);
            Vec3 centre = corners[0].add(corners[3]).scale(0.5D);
            for (int[] side : SIDES) {
                Vec3 middle = corners[side[0]].add(corners[side[1]]).scale(0.5D).subtract(centre);
                Direction toward = Direction.getNearest(middle.x, middle.y, middle.z);
                if (!joined(cells, cell, toward)) {
                    ends.add(corners[side[0]]);
                    ends.add(corners[side[1]]);
                }
            }
        }
        float[] edges = new float[ends.size() * 3];
        for (int i = 0; i < ends.size(); i++) {
            edges[i * 3] = (float) ends.get(i).x;
            edges[i * 3 + 1] = (float) ends.get(i).y;
            edges[i * 3 + 2] = (float) ends.get(i).z;
        }
        return edges;
    }

    /** Whether the set goes on across that side of the cell: round an edge, on along the face, or a step up or down. */
    private static boolean joined(Set<SurfaceCell> cells, SurfaceCell cell, Direction side) {
        var face = cell.face();
        var beside = cell.block().relative(side);
        return cells.contains(new SurfaceCell(beside, face))
            || cells.contains(new SurfaceCell(beside.relative(face), side.getOpposite()))
            || cells.contains(new SurfaceCell(cell.block(), side))
            || cells.contains(new SurfaceCell(beside.relative(face), face))
            || cells.contains(new SurfaceCell(beside.relative(face.getOpposite()), face));
    }

    /** A unit face has axis-aligned edges and needs no per-cell vectors, arrays or normalized directions. */
    private static void face(PoseStack.Pose pose, VertexConsumer vertices, SurfaceCell cell,
            float[] rgb, float alpha, int edges) {
        Direction face = cell.face();
        var axis = face.getAxis();
        double x = cell.x() + (axis == Direction.Axis.X ? 0.5D + face.getStepX() * 0.51D : 0);
        double y = cell.block().getY() + (axis == Direction.Axis.Y ? 0.5D + face.getStepY() * 0.51D : 0);
        double z = cell.z() + (axis == Direction.Axis.Z ? 0.5D + face.getStepZ() * 0.51D : 0);
        int ax = axis == Direction.Axis.X ? 0 : 1;
        int az = axis == Direction.Axis.X ? 1 : 0;
        int by = axis == Direction.Axis.Y ? 0 : 1;
        int bz = axis == Direction.Axis.Y ? 1 : 0;
        if (edges != 0) {
            if ((edges & 1) != 0) {
                axisSegment(pose, vertices, x, y, z, ax, 0, az, rgb, alpha);
            }
            if ((edges & 2) != 0) {
                axisSegment(pose, vertices, x + ax, y, z + az, 0, by, bz, rgb, alpha);
            }
            if ((edges & 4) != 0) {
                axisSegment(pose, vertices, x + ax, y + by, z + az + bz, -ax, 0, -az, rgb, alpha);
            }
            if ((edges & 8) != 0) {
                axisSegment(pose, vertices, x, y + by, z + bz, 0, -by, -bz, rgb, alpha);
            }
        } else {
            faceVertex(pose, vertices, x, y, z, rgb, alpha);
            faceVertex(pose, vertices, x, y, z, rgb, alpha);
            faceVertex(pose, vertices, x + ax, y, z + az, rgb, alpha);
            faceVertex(pose, vertices, x, y + by, z + bz, rgb, alpha);
            faceVertex(pose, vertices, x + ax, y + by, z + az + bz, rgb, alpha);
            faceVertex(pose, vertices, x + ax, y + by, z + az + bz, rgb, alpha);
        }
    }

    private static VertexConsumer faceVertex(PoseStack.Pose pose, VertexConsumer vertices,
            double x, double y, double z, float[] rgb, float alpha) {
        return vertices.addVertex(pose, (float) x, (float) y, (float) z).setColor(rgb[0], rgb[1], rgb[2], alpha);
    }

    private static void axisSegment(PoseStack.Pose pose, VertexConsumer lines, double x, double y, double z,
            int dx, int dy, int dz, float[] rgb, float alpha) {
        axisSegment(pose, lines, x, y, z, dx, dy, dz, 1, rgb, alpha);
    }

    private static void axisSegment(PoseStack.Pose pose, VertexConsumer lines, double x, double y, double z,
            int dx, int dy, int dz, int length, float[] rgb, float alpha) {
        faceVertex(pose, lines, x, y, z, rgb, alpha).setNormal(pose, dx, dy, dz);
        faceVertex(pose, lines, x + dx * length, y + dy * length, z + dz * length, rgb, alpha)
            .setNormal(pose, dx, dy, dz);
    }

    static void segment(PoseStack pose, VertexConsumer lines, Vec3 from, Vec3 to, float[] rgb, float alpha) {
        float dx = (float) (to.x - from.x);
        float dy = (float) (to.y - from.y);
        float dz = (float) (to.z - from.z);
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length == 0.0F) {
            return;
        }
        PoseStack.Pose last = pose.last();
        lines.addVertex(last, (float) from.x, (float) from.y, (float) from.z).setColor(rgb[0], rgb[1], rgb[2], alpha)
            .setNormal(last, dx / length, dy / length, dz / length);
        lines.addVertex(last, (float) to.x, (float) to.y, (float) to.z).setColor(rgb[0], rgb[1], rgb[2], alpha)
            .setNormal(last, dx / length, dy / length, dz / length);
    }

    /** The top of the ground under cells, as the height map a client is sent has it, within reach of the camera. */
    private record Ground(Level level, Vec3 camera, Set<SurfaceCell> surfaces) {

        Ground with(DistrictData.Plan plan) {
            return new Ground(level, camera, plan.surfaces());
        }

        boolean near(double x, double z) {
            double dx = x - camera.x;
            double dz = z - camera.z;
            return dx * dx + dz * dz < RANGE * RANGE && level.hasChunk((int) Math.floor(x) >> 4,
                (int) Math.floor(z) >> 4);
        }

        double highest(int x, int z) {
            return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z)
                + SLAB_HIGH * 2;
        }

        int top(int x, int z) {
            return DistrictOverlay.top(surfaces, x, z);
        }

        void slab(PoseStack pose, VertexConsumer fills, int x, int z, float[] rgb, float alpha) {
            if (!near(x + 0.5D, z + 0.5D)) {
                return;
            }
            // Only the top of the cell: a slab's sides between neighbours would stripe the ground.
            float y = (float) (top(x, z) + SLAB_HIGH);
            PoseStack.Pose last = pose.last();
            fills.addVertex(last, x, y, z).setColor(rgb[0], rgb[1], rgb[2], alpha);
            fills.addVertex(last, x, y, z).setColor(rgb[0], rgb[1], rgb[2], alpha);
            fills.addVertex(last, x + 1, y, z).setColor(rgb[0], rgb[1], rgb[2], alpha);
            fills.addVertex(last, x, y, z + 1).setColor(rgb[0], rgb[1], rgb[2], alpha);
            fills.addVertex(last, x + 1, y, z + 1).setColor(rgb[0], rgb[1], rgb[2], alpha);
            fills.addVertex(last, x + 1, y, z + 1).setColor(rgb[0], rgb[1], rgb[2], alpha);
        }
    }

    // ----------------------------------------------------------------------------------------------- the names

    /**
     * What the lots are for, over each one being planned and each one of the district picked, and each district's
     * kind over its middle: small words on a dark bed, as the view's buttons are.
     */
    static void labels(GuiGraphics graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        Level level = minecraft.level;
        if (level == null || !ClientDistricts.building() || minecraft.options.hideGui) {
            return;
        }
        Projection projection = new Projection(minecraft);
        Font font = minecraft.font;
        boolean tool = toolActive();
        DistrictTool drawing = DistrictTool.TOOL;
        Set<UUID> previewed = tool ? drawing.previewed() : Set.of();
        Optional<UUID> selected = tool ? drawing.selected() : Optional.empty();
        List<float[]> taken = new ArrayList<>();
        if (tool) {
            // The whole brush's refusal is told beside the pointer, not only when its centre happens to be flawed.
            var flaws = ClientGround.tally(drawing.brushColumns());
            if (drawing.warnsGround() && !flaws.isEmpty()) {
                Component words = Component.translatable("folkways.district.tool.ground_warning",
                    DistrictTool.groundReasons(flaws));
                int width = font.width(words) + 8;
                int x = (int) (minecraft.mouseHandler.xpos() * minecraft.getWindow().getGuiScaledWidth()
                    / minecraft.getWindow().getScreenWidth());
                int y = (int) (minecraft.mouseHandler.ypos() * minecraft.getWindow().getGuiScaledHeight()
                    / minecraft.getWindow().getScreenHeight());
                int left = Math.max(2, Math.min(x + 12, graphics.guiWidth() - width - 2));
                int top = Math.max(2, Math.min(y - 19, graphics.guiHeight() - 16));
                graphics.fill(left, top, left + width, top + 15, 0xD0201515);
                graphics.fill(left, top, left + 2, top + 15, WARNING_TEXT);
                graphics.drawString(font, words, left + 5, top + 4, WARNING_TEXT, true);
                taken.add(new float[]{left, top, left + width, top + 15});
            }
            drawing.preview().ifPresent(seen -> seen.plans().forEach(plan -> plan.lots().forEach(lot ->
                label(graphics, font, projection, plan, lot.centreX(), lot.centreZ(),
                    DistrictWindow.role(lot.role()), LABEL, taken))));
        }
        if (!shown()) {
            return;
        }
        for (DistrictData.Plan plan : ClientDistricts.near()) {
            if (plan.id().filter(previewed::contains).isPresent()) {
                continue;
            }
            if (plan.id().equals(selected)) {
                for (DistrictData.Lot lot : plan.lots()) {
                    Component words = DistrictWindow.role(lot.role());
                    if (!lot.state().isEmpty()) {
                        words = words.copy().append(" · ").append(DistrictWindow.lotState(lot.state()));
                    }
                    label(graphics, font, projection, plan, lot.centreX(), lot.centreZ(), words,
                        LABEL, taken);
                }
                continue;
            }
            if (plan.cells().isEmpty()) {
                continue;
            }
            double sx = 0;
            double sz = 0;
            for (long cell : plan.cells()) {
                sx += Cells.x(cell) + 0.5D;
                sz += Cells.z(cell) + 0.5D;
            }
            Component title = DistrictData.Kind.title(plan.kind());
            label(graphics, font, projection, plan, sx / plan.cells().size(), sz / plan.cells().size(), title,
                QUIET, taken);
        }
    }

    // Each set's floor by column, for the sets drawn lately: the outline of a large district asks the height of
    // every cell along it each frame, and a scan of the whole set for each would stall the picture.
    // A stroke being drawn grows in place, and is indexed again once it has.
    private record Floor(int size, java.util.Map<Long, SurfaceCell> columns) {
    }

    private static final java.util.Map<Set<SurfaceCell>, Floor> FLOORS = new java.util.IdentityHashMap<>();

    private static int top(Set<SurfaceCell> surfaces, int x, int z) {
        Floor indexed = FLOORS.get(surfaces);
        java.util.Map<Long, SurfaceCell> floor;
        if (indexed != null && indexed.size() == surfaces.size()) {
            floor = indexed.columns();
        } else {
            if (FLOORS.size() > 64) {
                FLOORS.clear();
            }
            floor = new java.util.HashMap<>();
            for (SurfaceCell cell : surfaces) {
                if (cell.face() == Direction.UP) {
                    floor.putIfAbsent(Cells.of(cell.x(), cell.z()), cell);
                }
            }
            FLOORS.put(surfaces, new Floor(surfaces.size(), floor));
        }
        SurfaceCell own = floor.get(Cells.of(x, z));
        if (own != null) {
            return own.block().getY() + 1;
        }
        return surfaces.stream().filter(cell -> cell.face() == Direction.UP)
            .min(java.util.Comparator.comparingInt(cell -> Math.abs(cell.x() - x) + Math.abs(cell.z() - z)))
            .or(() -> surfaces.stream().findFirst()).map(cell -> cell.block().getY() + 1).orElse(0);
    }

    private static void label(GuiGraphics graphics, Font font, Projection projection, DistrictData.Plan plan, double x,
            double z, Component words, int color, List<float[]> taken) {
        label(graphics, font, projection, x, top(plan.surfaces(), (int) Math.floor(x), (int) Math.floor(z)) + 0.5D, z,
            words, color, taken);
    }

    private static void label(GuiGraphics graphics, Font font, Projection projection, double x, double y,
            double z, Component words, int color, List<float[]> taken) {
        double dx = x - projection.origin.x;
        double dz = z - projection.origin.z;
        if (dx * dx + dz * dz > RANGE * RANGE) {
            return;
        }
        Optional<double[]> at = projection.point(new Vec3(x, y, z));
        if (at.isEmpty()) {
            return;
        }
        int width = font.width(words);
        float left = (float) at.get()[0] - width / 2.0F - 2;
        float top = (float) at.get()[1] - 6;
        float[] box = {left, top, left + width + 4, top + 11};
        // Words that would lie over others are left out, nearest first as they come.
        for (float[] other : taken) {
            if (box[0] < other[2] && box[2] > other[0] && box[1] < other[3] && box[3] > other[1]) {
                return;
            }
        }
        taken.add(box);
        graphics.fill(Math.round(box[0]), Math.round(box[1]), Math.round(box[2]), Math.round(box[3]), BED);
        graphics.drawString(font, words, Math.round(left + 2), Math.round(top + 2), color, true);
    }

    /** Where a point of the world shows on the screen, in GUI pixels. */
    private static final class Projection {
        private final Vec3 origin;
        private final Vec3 look;
        private final Vec3 left;
        private final Vec3 up;
        private final double halfWidth;
        private final double halfHeight;
        private final double scaleX;
        private final double scaleY;

        Projection(Minecraft minecraft) {
            Camera camera = minecraft.gameRenderer.getMainCamera();
            origin = camera.getPosition();
            look = new Vec3(camera.getLookVector());
            left = new Vec3(camera.getLeftVector());
            up = new Vec3(camera.getUpVector());
            halfWidth = minecraft.getWindow().getGuiScaledWidth() / 2.0D;
            halfHeight = minecraft.getWindow().getGuiScaledHeight() / 2.0D;
            double tangent = Math.tan(Math.toRadians(minecraft.options.fov().get()) / 2.0D);
            double aspect = minecraft.getWindow().getScreenWidth() / (double) minecraft.getWindow().getScreenHeight();
            scaleX = halfWidth / (tangent * aspect);
            scaleY = halfHeight / tangent;
        }

        Optional<double[]> point(Vec3 world) {
            Vec3 relative = world.subtract(origin);
            double depth = relative.dot(look);
            if (depth <= 0.05D) {
                return Optional.empty();
            }
            double x = halfWidth - relative.dot(left) * scaleX / depth;
            double y = halfHeight - relative.dot(up) * scaleY / depth;
            return x < 0 || y < 0 || x > 2 * halfWidth || y > 2 * halfHeight ? Optional.empty()
                : Optional.of(new double[]{x, y});
        }
    }
}

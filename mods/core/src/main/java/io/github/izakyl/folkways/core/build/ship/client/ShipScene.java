package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.gui.ui.elements.Scene;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.utils.data.BlockInfo;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.TrackedDummyWorld;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.izakyl.folkways.core.build.ship.RoomPort;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * The ship being drawn, in a world of its own: its rooms' blocks, a plug on the wall face of each free port (coloured
 * by the port's type), the room picked, the ship's centre of mass and any place an edit was refused, over a ground
 * grid. Its camera is steered as the view from above steers its own: the middle button turns it where it stands, or
 * with tactical controls pans it, and with Alt orbits; the walking keys fly it, jump and sneak climb and sink.
 */
@OnlyIn(Dist.CLIENT)
final class ShipScene extends Scene {

    final WiringOverlay wiring = new WiringOverlay();

    /** A free port's marker: the cell in front of it, where a room joined there would begin. */
    record Mark(BlockPos at, ShipAssembly.End end, RoomPort port) {
    }

    // Markers are barriers: unseen, but the pointer finds them as it finds any block.
    private static final BlockState MARKER = Blocks.BARRIER.defaultBlockState();
    // LDLib2's camera is perspective with this vertical field of view.
    private static final double FOV = Math.toRadians(60);
    // How much of the view the framed ship may take, edge to edge.
    private static final double FILL = 0.86;
    private static final float WHEEL = 1.15f;
    private static final float DEGREES_A_PIXEL = 0.3f;
    private static final double CLIMB_A_SECOND = 8.0;
    // The ground grid's reach beyond the ship, and its colour.
    private static final int GRID_REACH = 24;
    private static final int GRID = 0x5C7A88;
    private static final Object CAMERA_DRAG = new Object();

    /** What a middle-button drag does, decided when the button goes down. */
    enum Drag { TURN, PAN, ORBIT }

    private Drag drag = Drag.TURN;
    private boolean steering;
    private Runnable emptied = () -> { };

    private static final Object RESIZE = new Object();
    private Map<BlockPos, java.util.function.IntConsumer> handles = Map.of();
    private java.util.function.IntConsumer resizing;
    private double distance;

    void handles(Map<BlockPos, java.util.function.IntConsumer> controls) {
        handles = Map.copyOf(controls);
    }

    private final TrackedDummyWorld world = new TrackedDummyWorld();
    private final Map<BlockPos, Mark> marks = new LinkedHashMap<>();
    private Optional<BoundingBox> picked = Optional.empty();
    private Optional<ShipAssembly.End> port = Optional.empty();
    private List<BoundingBox> refused = List.of();
    private Optional<SableBalance.Balance> balance = Optional.empty();
    private List<BlockPos> multipartCables = List.of();
    private boolean framed;
    private Optional<BoundingBox> extent = Optional.empty();

    private final EditMotion motion = new EditMotion();
    private record Reframe(Vec3 from, Vec3 to, float startZoom, float endZoom) { }
    private Reframe reframe;
    private double frameTime;

    private final boolean weigh;

    ShipScene() {
        this(true);
    }

    ShipScene(boolean weigh) {
        this.weigh = weigh;
        createScene(world);
        // The left button picks; the camera is the middle button's, the wheel's and the keys'.
        useOrtho(false).setDraggable(false).setScalable(true).setIntractable(true)
            .setRenderFacing(true).setRenderSelect(false).setShowHoverBlockTips(false);
    }

    /** Lays the ship's blocks and markers; the camera is set to it the first time there is something to see. */
    void show(Map<BlockPos, BlockState> cells, List<Mark> free, List<BlockPos> multipartCables) {
        this.multipartCables = List.copyOf(multipartCables);
        motion.show(cells, framed || weigh);
        world.clear();
        marks.clear();
        Map<BlockPos, BlockInfo> laid = new LinkedHashMap<>();
        cells.forEach((at, state) -> {
            if (!state.isAir()) {
                laid.put(at, BlockInfo.fromBlockState(state));
            }
        });
        for (Mark mark : free) {
            if (!laid.containsKey(mark.at())) {
                marks.put(mark.at(), mark);
                laid.put(mark.at(), BlockInfo.fromBlockState(MARKER));
            }
        }
        for (BlockPos at : handles.keySet()) {
            laid.putIfAbsent(at, BlockInfo.fromBlockState(MARKER));
        }
        world.addBlocks(laid);
        extent = BoundingBox.encapsulatingPositions(laid.keySet());
        balance = !weigh ? Optional.empty() : SableBalance.of(cells.entrySet().stream().filter(entry -> !entry.getValue().isAir())
            .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
        // Laying the blocks turns LDLib2's camera on them afresh; the player's own view is kept.
        Vector3f center = getCenter() == null ? null : new Vector3f(getCenter());
        float zoom = getZoom();
        float yaw = getRotationYaw();
        float pitch = getRotationPitch();
        setRenderedCore(laid.keySet(), motion);
        if ((framed || laid.isEmpty()) && center != null) {
            setCameraYawAndPitch(yaw, pitch);
            setCenter(center);
            setZoom(zoom);
        }
        if (!framed && !laid.isEmpty()) {
            setCameraYawAndPitch(135, 30);
            frame(extent.orElseThrow());
            framed = true;
        }
    }

    Optional<SableBalance.Balance> balance() {
        return balance;
    }

    /**
     * Turns the camera on a box from where it fills most of the view: each corner is seen from the present angle and
     * the camera stands just far enough off for all of them, then slides so the box sits in the middle.
     */
    void frame(BoundingBox box) {
        Vec3 middle = new Vec3((box.minX() + box.maxX() + 1) / 2.0, (box.minY() + box.maxY() + 1) / 2.0,
            (box.minZ() + box.maxZ() + 1) / 2.0);
        double yaw = Math.toRadians(getRotationYaw());
        double pitch = Math.toRadians(getRotationPitch());
        Vec3 back = new Vec3(Math.cos(yaw), Math.tan(pitch), Math.sin(yaw)).normalize();
        Vec3 right = back.scale(-1).cross(new Vec3(0, 1, 0)).normalize();
        Vec3 up = right.cross(back.scale(-1)).normalize();
        double width = getContentWidth();
        double height = getContentHeight();
        double aspect = width > 1 && height > 1 ? width / height : 1;
        double tall = Math.tan(FOV / 2) * FILL;
        double wide = tall * aspect;
        double distance = 1;
        for (int pass = 0; pass < 3; pass++) {
            distance = 1;
            for (Vec3 corner : corners(box)) {
                Vec3 off = corner.subtract(middle);
                double near = off.dot(back);
                distance = Math.max(distance, near + Math.abs(off.dot(right)) / wide);
                distance = Math.max(distance, near + Math.abs(off.dot(up)) / tall);
            }
            // Nearer corners look bigger; the middle of what is seen is moved back to the middle of the view.
            double left = Double.MAX_VALUE;
            double rightmost = -Double.MAX_VALUE;
            double low = Double.MAX_VALUE;
            double high = -Double.MAX_VALUE;
            for (Vec3 corner : corners(box)) {
                Vec3 off = corner.subtract(middle);
                double depth = distance - off.dot(back);
                left = Math.min(left, off.dot(right) / depth);
                rightmost = Math.max(rightmost, off.dot(right) / depth);
                low = Math.min(low, off.dot(up) / depth);
                high = Math.max(high, off.dot(up) / depth);
            }
            middle = middle.add(right.scale((left + rightmost) / 2 * distance))
                .add(up.scale((low + high) / 2 * distance));
        }
        if (!framed) {
            centre(middle);
            setZoom((float) distance);
        } else {
            reframe = new Reframe(centre(), middle, getZoom(), (float) distance);
            frameTime = 0;
        }
    }

    void advance(double seconds) {
        motion.advance(seconds);
        if (reframe != null) {
            frameTime += seconds;
            double t = Math.min(1, frameTime / .32);
            double ease = t * t * (3 - 2 * t);
            centre(reframe.from().lerp(reframe.to(), ease));
            setZoom(Mth.lerp((float) ease, reframe.startZoom(), reframe.endZoom()));
            if (t >= 1) {
                reframe = null;
            }
        }
    }

    int resizeSteps() {
        return (int) Math.round(distance / 6);
    }

    boolean resizing() {
        return resizing != null;
    }

    private static List<Vec3> corners(BoundingBox box) {
        double x0 = box.minX();
        double y0 = box.minY();
        double z0 = box.minZ();
        double x1 = box.maxX() + 1;
        double y1 = box.maxY() + 1;
        double z1 = box.maxZ() + 1;
        return List.of(new Vec3(x0, y0, z0), new Vec3(x1, y0, z0), new Vec3(x0, y1, z0), new Vec3(x1, y1, z0),
            new Vec3(x0, y0, z1), new Vec3(x1, y0, z1), new Vec3(x0, y1, z1), new Vec3(x1, y1, z1));
    }

    // LDLib2 steps the distance by half a block a notch, which a ship twenty blocks off hardly feels; a notch here
    // moves the camera by a share of its distance, near or far.
    @Override
    protected void onMouseWheel(UIEvent event) {
        if (event.target != this || event.deltaY == 0) {
            return;
        }
        reframe = null;
        setZoom(Mth.clamp(getZoom() * (event.deltaY < 0 ? WHEEL : 1 / WHEEL), 2f, 400f));
        event.stopPropagation();
    }

    // ------------------------------------------------------------------------------------------- the camera

    /** Where the camera stands: off the centre it turns about, by the zoom, along the yaw and pitch. */
    private Vec3 back() {
        double yaw = Math.toRadians(getRotationYaw());
        double pitch = Math.toRadians(getRotationPitch());
        return new Vec3(Math.cos(pitch) * Math.cos(yaw), Math.sin(pitch), Math.cos(pitch) * Math.sin(yaw));
    }

    private Vec3 centre() {
        Vector3f at = getCenter();
        return at == null ? Vec3.ZERO : new Vec3(at.x, at.y, at.z);
    }

    private void centre(Vec3 at) {
        setCenter(new Vector3f((float) at.x, (float) at.y, (float) at.z));
    }

    // Ahead, flat on the ground, and to the right of it, as the camera faces.
    private Vec3 ahead() {
        double yaw = Math.toRadians(getRotationYaw());
        return new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
    }

    private Vec3 right() {
        Vec3 ahead = ahead();
        return new Vec3(-ahead.z, 0, ahead.x);
    }

    /** Flies the camera over the ground and up or down, for the time one frame took; faster the farther off it is. */
    void fly(double ahead, double aside, double climb, double seconds) {
        if (ahead == 0 && aside == 0 && climb == 0) {
            return;
        }
        reframe = null;
        Vec3 moved = new Vec3(0, climb * CLIMB_A_SECOND * seconds, 0);
        if (ahead != 0 || aside != 0) {
            double speed = Math.max(6.0, getZoom() * 0.9);
            moved = moved.add(ahead().scale(ahead).add(right().scale(aside)).normalize().scale(speed * seconds));
        }
        centre(centre().add(moved));
    }

    // Turns where the camera stands: what it looks at swings round it.
    private void turn(double dragX, double dragY) {
        Vec3 eye = centre().add(back().scale(getZoom()));
        setCameraYawAndPitch(getRotationYaw() + (float) dragX * DEGREES_A_PIXEL,
            Mth.clamp(getRotationPitch() + (float) dragY * DEGREES_A_PIXEL, -89.9f, 89.9f));
        centre(eye.subtract(back().scale(getZoom())));
    }

    // Swings the camera round what it looks at.
    private void orbit(double dragX, double dragY) {
        setCameraYawAndPitch(getRotationYaw() + (float) dragX * DEGREES_A_PIXEL,
            Mth.clamp(getRotationPitch() + (float) dragY * DEGREES_A_PIXEL, -89.9f, 89.9f));
    }

    // Slides the camera so the point under the pointer stays under it, as the ground does in the view from above.
    private void pan(double dragX, double dragY) {
        double perPixel = 2 * getZoom() * Math.tan(FOV / 2) / Math.max(1, getContentHeight());
        double slope = Math.max(0.25, Math.abs(Math.sin(Math.toRadians(getRotationPitch()))));
        centre(centre().add(right().scale(-dragX * perPixel)).add(ahead().scale(dragY * perPixel / slope)));
    }

    /** What a click on no block does: leave what was picked. */
    void onEmpty(Runnable pressed) {
        emptied = pressed;
    }

    /** Whether the middle button is steering the camera now. */
    boolean steering() {
        return steering;
    }

    @Override
    protected void onMouseDown(UIEvent event) {
        var hover = getLastHoverPosFace();
        if (event.button == 0 && isHover() && hover != null && handles.containsKey(hover.pos())) {
            reframe = null;
            resizing = handles.get(hover.pos());
            distance = 0;
            startDrag(RESIZE, null);
            event.stopPropagation();
            return;
        }
        if (event.button == 2 && isHover()) {
            reframe = null;
            boolean tactical = io.github.izakyl.folkways.core.front.client.PersonalCameraControls
                .globalTacticalControls();
            drag = !tactical ? Drag.TURN
                : net.minecraft.client.gui.screens.Screen.hasAltDown() ? Drag.ORBIT : Drag.PAN;
            steering = true;
            startDrag(CAMERA_DRAG, null);
            event.stopPropagation();
            return;
        }
        super.onMouseDown(event);
    }

    @Override
    protected void onDragSourceUpdate(UIEvent event) {
        if (resizing != null && event.dragHandler != null && event.dragHandler.getDraggingObject() == RESIZE) {
            distance -= event.deltaY;
            return;
        }
        if (event.target == this && event.dragHandler != null
                && event.dragHandler.getDraggingObject() == CAMERA_DRAG) {
            switch (drag) {
                case TURN -> turn(event.deltaX, event.deltaY);
                case PAN -> pan(event.deltaX, event.deltaY);
                case ORBIT -> orbit(event.deltaX, event.deltaY);
            }
            return;
        }
        super.onDragSourceUpdate(event);
    }

    @Override
    protected void onMouseUp(UIEvent event) {
        if (event.button == 0 && resizing != null) {
            var release = resizing;
            resizing = null;
            int steps = resizeSteps();
            if (steps != 0) {
                release.accept(steps);
            }
            return;
        }
        if (event.button == 2) {
            steering = false;
            return;
        }
        if (event.button == 0 && isHover() && getLastHoverPosFace() == null && getLastClickPosFace() == null) {
            emptied.run();
        }
        super.onMouseUp(event);
    }

    void unframe() {
        reframe = null;
        framed = false;
    }

    Optional<Mark> mark(BlockPos at) {
        return Optional.ofNullable(marks.get(at));
    }

    Optional<Mark> hovered() {
        var hover = getLastHoverPosFace();
        return hover == null ? Optional.empty() : mark(hover.pos());
    }

    void picked(Optional<BoundingBox> room, Optional<ShipAssembly.End> chosen) {
        picked = room;
        port = chosen;
    }

    void refused(List<BoundingBox> where) {
        refused = List.copyOf(where);
    }

    @Override
    protected void renderBeforeBatchEnd(MultiBufferSource buffers, float partialTicks) {
        PoseStack pose = new PoseStack();
        Optional<Mark> under = hovered();
        // Through the walls first, faintly, so a port round the back is still to be found.
        VertexConsumer through = buffers.getBuffer(Xray.FILL);
        wiring.render(pose, through);
        for (Mark mark : marks.values()) {
            fill(pose, through, plug(mark, false), ShipLook.typeColor(mark.port().type()), 0.16f);
        }
        for (BlockPos at : handles.keySet()) {
            fill(pose, through, new AABB(at).deflate(0.09), ShipLook.PICKED, 0.85f);
        }
        balance.ifPresent(found -> fill(pose, through, new AABB(found.centre(), found.centre()).inflate(0.22),
            ShipLook.BALANCE, 0.9f));
        // A refused place is usually inside the ship, where the rooms would meet; it shows through the walls.
        for (BoundingBox box : refused) {
            fill(pose, through, AABB.of(box).inflate(0.01), ShipLook.CLASH, 0.3f);
        }

        VertexConsumer solid = buffers.getBuffer(RenderType.debugFilledBox());
        motion.draw(pose, solid);
        // AE2 cable buses need a part entity to render; mark their routed cells in the block-only preview.
        for (BlockPos at : multipartCables) {
            int color = ShipLook.typeColor("ae2");
            LevelRenderer.addChainedFilledBoxVertices(pose, solid, at.getX() + 0.3, at.getY() + 0.3,
                at.getZ() + 0.3, at.getX() + 0.7, at.getY() + 0.7, at.getZ() + 0.7,
                red(color), green(color), blue(color), 0.8f);
        }
        for (Mark mark : marks.values()) {
            boolean lit = chosen(mark) || under.filter(mark::equals).isPresent();
            fill(pose, solid, plug(mark, lit), ShipLook.typeColor(mark.port().type()), lit ? 0.95f : 0.75f);
        }

        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        ground(pose, lines);
        for (Mark mark : marks.values()) {
            boolean over = under.filter(mark::equals).isPresent();
            int edge = chosen(mark) ? ShipLook.PICKED : over ? 0xFFFFFF : 0x15181C;
            outline(pose, lines, plug(mark, chosen(mark) || over).inflate(0.01), edge);
        }
        picked.ifPresent(box -> outline(pose, lines, AABB.of(box).inflate(0.03), ShipLook.PICKED));

        VertexConsumer cross = buffers.getBuffer(Xray.LINES);
        for (BoundingBox box : refused) {
            outline(pose, cross, AABB.of(box).inflate(0.02), ShipLook.CLASH);
        }
        balance.ifPresent(found -> {
            Vec3 at = found.centre();
            outline(pose, cross, new AABB(at.x - 1.2, at.y, at.z, at.x + 1.2, at.y, at.z), ShipLook.BALANCE);
            outline(pose, cross, new AABB(at.x, at.y - 1.2, at.z, at.x, at.y + 1.2, at.z), ShipLook.BALANCE);
            outline(pose, cross, new AABB(at.x, at.y, at.z - 1.2, at.x, at.y, at.z + 1.2), ShipLook.BALANCE);
        });
    }

    // A grid a block under the ship, so the view has a ground to fly over and to tell up from down by.
    private void ground(PoseStack pose, VertexConsumer lines) {
        Optional<BoundingBox> ship = extent;
        int y = ship.map(box -> box.minY() - 1).orElse(-1);
        int x0 = ship.map(BoundingBox::minX).orElse(0) - GRID_REACH;
        int x1 = ship.map(BoundingBox::maxX).orElse(0) + 1 + GRID_REACH;
        int z0 = ship.map(BoundingBox::minZ).orElse(0) - GRID_REACH;
        int z1 = ship.map(BoundingBox::maxZ).orElse(0) + 1 + GRID_REACH;
        float r = red(GRID);
        float g = green(GRID);
        float b = blue(GRID);
        var at = pose.last();
        for (int x = x0; x <= x1; x++) {
            float alpha = Math.floorMod(x, 8) == 0 ? 0.55f : 0.22f;
            lines.addVertex(at, x, y, z0).setColor(r, g, b, alpha).setNormal(at, 0, 0, 1);
            lines.addVertex(at, x, y, z1).setColor(r, g, b, alpha).setNormal(at, 0, 0, 1);
        }
        for (int z = z0; z <= z1; z++) {
            float alpha = Math.floorMod(z, 8) == 0 ? 0.55f : 0.22f;
            lines.addVertex(at, x0, y, z).setColor(r, g, b, alpha).setNormal(at, 1, 0, 0);
            lines.addVertex(at, x1, y, z).setColor(r, g, b, alpha).setNormal(at, 1, 0, 0);
        }
    }

    private boolean chosen(Mark mark) {
        return port.filter(mark.end()::equals).isPresent();
    }

    /**
     * A port's marker: a square plug standing out from the wall face the port is on, filling most of the face, so it
     * reads from the side as well as head on. One lit up stands out further and wider.
     */
    static AABB plug(Mark mark, boolean lit) {
        Direction face = mark.port().face();
        double margin = lit ? 0.02 : 0.1;
        double depth = lit ? 0.8 : 0.62;
        BlockPos at = mark.at();
        double[] low = {at.getX() + margin, at.getY() + margin, at.getZ() + margin};
        double[] high = {at.getX() + 1 - margin, at.getY() + 1 - margin, at.getZ() + 1 - margin};
        int axis = face.getAxis().ordinal();
        double wall = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? at.get(face.getAxis())
            : at.get(face.getAxis()) + 1;
        if (face.getAxisDirection() == Direction.AxisDirection.POSITIVE) {
            low[axis] = wall;
            high[axis] = wall + depth;
        } else {
            low[axis] = wall - depth;
            high[axis] = wall;
        }
        return new AABB(low[0], low[1], low[2], high[0], high[1], high[2]);
    }

    static void fill(PoseStack pose, VertexConsumer buffer, AABB box, int color, float alpha) {
        LevelRenderer.addChainedFilledBoxVertices(pose, buffer, box.minX, box.minY, box.minZ, box.maxX, box.maxY,
            box.maxZ, red(color), green(color), blue(color), alpha);
    }

    private static void outline(PoseStack pose, VertexConsumer buffer, AABB box, int color) {
        LevelRenderer.renderLineBox(pose, buffer, box, red(color), green(color), blue(color), 1f);
    }

    private static float red(int color) {
        return (color >> 16 & 0xFF) / 255f;
    }

    private static float green(int color) {
        return (color >> 8 & 0xFF) / 255f;
    }

    private static float blue(int color) {
        return (color & 0xFF) / 255f;
    }

    /** Render types that draw over the ship's blocks rather than behind them. */
    private static final class Xray extends RenderType {

        static final RenderType FILL = create("folkways_ship_xray_fill", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLE_STRIP, 4096, false, true, CompositeState.builder()
                .setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setDepthTestState(NO_DEPTH_TEST).setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL)
                .createCompositeState(false));

        static final RenderType LINES = create("folkways_ship_xray_lines", DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.LINES, 1024, false, false, CompositeState.builder()
                .setShaderState(RENDERTYPE_LINES_SHADER).setLineState(new LineStateShard(java.util.OptionalDouble.of(2)))
                .setLayeringState(VIEW_OFFSET_Z_LAYERING).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setDepthTestState(NO_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                .setCullState(NO_CULL).createCompositeState(false));

        private Xray(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling,
                boolean sorted, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbling, sorted, setup, clear);
        }
    }
}

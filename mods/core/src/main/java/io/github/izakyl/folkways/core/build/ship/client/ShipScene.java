package io.github.izakyl.folkways.core.build.ship.client;

import com.lowdragmc.lowdraglib2.client.scene.ISceneBlockRenderHook;
import com.lowdragmc.lowdraglib2.client.scene.WorldSceneRenderer.VertexConsumerWrapper;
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
import java.util.Set;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * The drawing, in a world of its own, in four layers: the blocks; what the editor's layers show over them (routes,
 * port plugs, refused places, the centre of mass, marked ground), fading the blocks that are not part of it; the
 * handles of what is picked, an arrow along each axis it moves on and a knob on each face it grows from; and a ghost
 * of whatever is held, following the pointer. Its camera is steered as the view from above steers its own: the
 * middle button pans it and with Alt orbits; the walking keys fly it, jump and sneak climb and sink.
 */
@OnlyIn(Dist.CLIENT)
final class ShipScene extends Scene {

    final EditorLayers layers;
    final WiringOverlay wiring;

    /** A free port's marker: the cell in front of it, where a room joined there would begin. */
    record Mark(BlockPos at, ShipAssembly.End end, RoomPort port) {
    }

    /** What a handle does when dragged: moves the box along its way, or grows the box's face on that side. */
    enum Grip { MOVE, SIZE }

    /** A handle in the cell it stands in: dragging it along its way calls back with whole blocks. */
    record Handle(Direction way, Grip grip, BoundingBox box, IntConsumer moved) {
    }

    /** Something the left and right buttons do in place of picking: placing what is held, painting the ground. */
    interface Tool {
        boolean down(int button);

        default void up(int button) {
        }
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
    private static final Object HANDLE_DRAG = new Object();
    // Each axis in the colours editors everywhere give them.
    private static final int AXIS_X = 0xE8574C;
    private static final int AXIS_Y = 0x7CCB4E;
    private static final int AXIS_Z = 0x4F9BEA;
    private static final float DIM = 0.34f;
    private static final float SHELL_ALPHA = 0.22f;

    /** What a middle-button drag does, decided when the button goes down. */
    enum Drag { PAN, ORBIT }

    private Drag drag = Drag.PAN;
    private boolean steering;
    private Runnable emptied = () -> { };
    private Tool tool;
    private Tool pressedBy;
    private boolean pressedEmpty;

    private Map<BlockPos, Handle> handles = Map.of();
    private Handle dragging;
    private double dragX;
    private double dragY;
    private float pointerX;
    private float pointerY;

    private final TrackedDummyWorld world = new TrackedDummyWorld();
    private final Map<BlockPos, Mark> marks = new LinkedHashMap<>();
    private Optional<BoundingBox> picked = Optional.empty();
    private Optional<ShipAssembly.End> port = Optional.empty();
    private List<BoundingBox> refused = List.of();
    private Optional<SableBalance.Balance> balance = Optional.empty();
    private List<BlockPos> multipartCables = List.of();
    private Set<BlockPos> focus = Set.of();
    private List<BlockPos> models = List.of();
    private List<BlockPos> shell = List.of();
    private List<BlockPos> animated = List.of();
    private List<Zone> zones = List.of();
    private Map<BlockPos, BlockState> ghost = Map.of();
    private boolean ghostFits;
    private boolean framed;
    private Optional<BoundingBox> extent = Optional.empty();
    // Unset, the ground is a block under the drawing.
    private Integer groundY;

    /** Ground marked in a colour, as an excluded cell or a cell a brush is passing over. */
    record Zone(BoundingBox box, int color, float alpha) {
    }

    private final EditMotion motion = new EditMotion();
    private final Look look = new Look();
    private record Reframe(Vec3 from, Vec3 to, float startZoom, float endZoom) { }
    private Reframe reframe;
    private double frameTime;

    private final boolean weigh;

    ShipScene(boolean weigh, EditorLayers layers) {
        this.weigh = weigh;
        this.layers = layers;
        this.wiring = new WiringOverlay(layers);
        createScene(world);
        // The left button picks; the camera is the middle button's, the wheel's and the keys'.
        useOrtho(false).setDraggable(false).setScalable(true).setIntractable(true)
            .setRenderFacing(true).setRenderSelect(false).setShowHoverBlockTips(false);
    }

    /** Sets what the pointer over the scene is told; nothing to say leaves no tooltip, not an empty box. */
    static void tip(ShipScene scene, Component text) {
        scene.style(style -> {
            if (text.getString().isEmpty()) {
                style.tooltips();
            } else {
                style.tooltips(text);
            }
        });
    }

    void handles(Map<BlockPos, Handle> controls) {
        handles = Map.copyOf(controls);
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
        Optional<BoundingBox> solid = BoundingBox.encapsulatingPositions(laid.keySet());
        if (layers.on(EditorLayers.Layer.PORTS)) {
            for (Mark mark : free) {
                if (!laid.containsKey(mark.at())) {
                    marks.put(mark.at(), mark);
                    laid.put(mark.at(), BlockInfo.fromBlockState(MARKER));
                }
            }
        }
        for (BlockPos at : handles.keySet()) {
            laid.putIfAbsent(at, BlockInfo.fromBlockState(MARKER));
        }
        world.addBlocks(laid);
        extent = solid.isPresent() ? solid : BoundingBox.encapsulatingPositions(laid.keySet());
        balance = !weigh ? Optional.empty() : SableBalance.of(cells.entrySet().stream().filter(entry -> !entry.getValue().isAir())
            .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
        // Laying the blocks turns LDLib2's camera on them afresh; the player's own view is kept.
        Vector3f center = getCenter() == null ? null : new Vector3f(getCenter());
        float zoom = getZoom();
        float yaw = getRotationYaw();
        float pitch = getRotationPitch();
        renderer.removeAllRenderedBlocks();
        setRenderedCore(laid.keySet(), look);
        models = layers.on(EditorLayers.Layer.WIRING) ? List.copyOf(laid.keySet()) : List.of();
        splitShell();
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

    /** The editor can supply the routes before or after the rest of the drawing. */
    void focus(Set<BlockPos> lit) {
        if (!focus.equals(lit)) {
            focus = Set.copyOf(lit);
            splitShell();
        }
    }

    // Keep the complete core for picking and framing. Only the wiring goes through the normal opaque pass.
    private void splitShell() {
        if (models.isEmpty()) {
            shell = List.of();
            animated = List.of();
            return;
        }
        renderer.removeAllRenderedBlocks();
        renderer.addRenderedBlocks(models.stream().filter(focus::contains).toList(), look);
        shell = models.stream().filter(at -> !focus.contains(at)).toList();
        animated = shell.stream().filter(at -> world.getBlockState(at).getRenderShape()
            == RenderShape.ENTITYBLOCK_ANIMATED).toList();
    }

    void zones(List<Zone> marked) {
        zones = List.copyOf(marked);
    }

    /** What is held, where it would go, and whether it may go there. */
    void ghost(Map<BlockPos, BlockState> cells, boolean fits) {
        ghost = Map.copyOf(cells);
        ghostFits = fits;
    }

    void noGhost() {
        ghost = Map.of();
    }

    void tool(Tool using) {
        tool = using;
    }

    /** The height the ground is under the drawing: a cell found there stands on it. */
    void ground(int y) {
        groundY = y;
    }

    /** Turns the camera on a box at the angle it would first see one from, as a fresh drawing is. */
    void frameFresh(BoundingBox box) {
        setCameraYawAndPitch(135, 30);
        framed = false;
        frame(box);
        framed = true;
    }

    /** Looks straight along an axis from above at this pitch, then frames the box. */
    void frameAlong(BoundingBox box, float yaw, float pitch) {
        setCameraYawAndPitch(yaw, pitch);
        framed = false;
        frame(box);
        framed = true;
    }

    /**
     * Turns the camera on a box from where it fills most of the view: each corner is seen from the present angle and
     * the camera stands just far enough off for all of them, then slides so the box sits in the middle.
     */
    void frame(BoundingBox box) {
        Vec3 middle = new Vec3((box.minX() + box.maxX() + 1) / 2.0, (box.minY() + box.maxY() + 1) / 2.0,
            (box.minZ() + box.maxZ() + 1) / 2.0);
        Vec3 back = back();
        Vec3 right = back.scale(-1).cross(new Vec3(0, 1, 0)).normalize();
        Vec3 up = right.cross(back.scale(-1)).normalize();
        double tall = Math.tan(FOV / 2) * FILL;
        double wide = tall * aspect();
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

    double aspect() {
        double width = getContentWidth();
        double height = getContentHeight();
        return width > 1 && height > 1 ? width / height : 1;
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

    /** Where the pointer is, in the screen's scaled pixels; the editor tells it every frame. */
    void pointer(float x, float y) {
        pointerX = x;
        pointerY = y;
    }

    /** How many blocks the handle being dragged has gone along its way. */
    int resizeSteps() {
        if (dragging == null) {
            return 0;
        }
        double[] screen = onScreen(dragging);
        double length = screen[0] * screen[0] + screen[1] * screen[1];
        if (length < 0.04) {
            // An axis pointing at the camera: dragging up the screen goes along it.
            return (int) Math.round(-dragY / 6);
        }
        return (int) Math.round((dragX * screen[0] + dragY * screen[1]) / length);
    }

    boolean resizing() {
        return dragging != null;
    }

    // How many screen pixels one block along the handle's way covers, across and down the screen.
    private double[] onScreen(Handle handle) {
        Vec3 back = back();
        Vec3 forward = back.scale(-1);
        Vec3 right = forward.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 up = right.cross(forward).normalize();
        Vec3 eye = centre().add(back.scale(getZoom()));
        BoundingBox box = handle.box();
        Vec3 at = new Vec3((box.minX() + box.maxX() + 1) / 2.0, (box.minY() + box.maxY() + 1) / 2.0,
            (box.minZ() + box.maxZ() + 1) / 2.0);
        double depth = Math.max(1, at.subtract(eye).dot(forward));
        double perPixel = 2 * depth * Math.tan(FOV / 2) / Math.max(1, getContentHeight());
        var normal = handle.way().getNormal();
        Vec3 way = new Vec3(normal.getX(), normal.getY(), normal.getZ());
        return new double[] {way.dot(right) / perPixel, -way.dot(up) / perPixel};
    }

    /** The cell of the ground under the pointer, where a ray from the camera meets it. */
    Optional<BlockPos> groundUnderPointer() {
        Vec3 back = back();
        Vec3 forward = back.scale(-1);
        Vec3 right = forward.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 up = right.cross(forward).normalize();
        double width = Math.max(1, getContentWidth());
        double height = Math.max(1, getContentHeight());
        double across = (pointerX - getContentX()) / width * 2 - 1;
        double down = 1 - (pointerY - getContentY()) / height * 2;
        double tall = Math.tan(FOV / 2);
        Vec3 ray = forward.add(right.scale(across * tall * aspect())).add(up.scale(down * tall));
        Vec3 eye = centre().add(back.scale(getZoom()));
        if (Math.abs(ray.y) < 1e-6) {
            return Optional.empty();
        }
        double plane = groundY != null ? groundY : extent.map(box -> (box.minY() + box.maxY() + 1) / 2.0).orElse(0.0);
        double t = (plane - eye.y) / ray.y;
        if (t <= 0 || t > 2000) {
            return Optional.empty();
        }
        Vec3 hit = eye.add(ray.scale(t));
        return Optional.of(new BlockPos(Mth.floor(hit.x), Mth.floor(plane), Mth.floor(hit.z)));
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

    /** The handle under the pointer, if any. */
    Optional<Handle> hoveredHandle() {
        var hover = getLastHoverPosFace();
        return hover == null ? Optional.empty() : Optional.ofNullable(handles.get(hover.pos()));
    }

    @Override
    protected void onMouseDown(UIEvent event) {
        var hover = getLastHoverPosFace();
        pressedEmpty = false;
        if (event.button == 0 && tool == null && isHover() && hover != null && handles.containsKey(hover.pos())) {
            reframe = null;
            dragging = handles.get(hover.pos());
            dragX = 0;
            dragY = 0;
            startDrag(HANDLE_DRAG, null);
            event.stopPropagation();
            return;
        }
        if (event.button == 2 && isHover()) {
            reframe = null;
            // Overhead's controls: middle-drag pans, Alt-middle-drag orbits.
            drag = net.minecraft.client.gui.screens.Screen.hasAltDown() ? Drag.ORBIT : Drag.PAN;
            steering = true;
            startDrag(CAMERA_DRAG, null);
            event.stopPropagation();
            return;
        }
        pressedEmpty = event.button == 0 && isHover() && hover == null;
        if (tool != null && isHover() && tool.down(event.button)) {
            pressedEmpty = false;
            pressedBy = tool;
            event.stopPropagation();
            return;
        }
        super.onMouseDown(event);
    }

    @Override
    protected void onDragSourceUpdate(UIEvent event) {
        if (dragging != null && event.dragHandler != null && event.dragHandler.getDraggingObject() == HANDLE_DRAG) {
            dragX += event.deltaX;
            dragY += event.deltaY;
            return;
        }
        if (event.target == this && event.dragHandler != null
                && event.dragHandler.getDraggingObject() == CAMERA_DRAG) {
            switch (drag) {
                case PAN -> pan(event.deltaX, event.deltaY);
                case ORBIT -> orbit(event.deltaX, event.deltaY);
            }
            return;
        }
        super.onDragSourceUpdate(event);
    }

    @Override
    protected void onMouseUp(UIEvent event) {
        if (event.button == 0 && dragging != null) {
            var release = dragging;
            int steps = resizeSteps();
            dragging = null;
            if (steps != 0) {
                release.moved().accept(steps);
            }
            return;
        }
        if (event.button == 2) {
            steering = false;
            return;
        }
        // The press a tool took is its own to the end, even when the tool has put itself away meanwhile.
        if (pressedBy != null) {
            Tool taking = pressedBy;
            pressedBy = null;
            taking.up(event.button);
            return;
        }
        // Only a press that began on empty space and ends there leaves what was picked.
        if (event.button == 0 && pressedEmpty && isHover() && getLastHoverPosFace() == null) {
            pressedEmpty = false;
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

    List<Mark> marks() {
        return List.copyOf(marks.values());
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
        if (!shell.isEmpty()) {
            drawShell(pose, buffers.getBuffer(Xray.SHELL), partialTicks);
        }
        boolean showRefused = layers.on(EditorLayers.Layer.REFUSED);
        boolean showBalance = layers.on(EditorLayers.Layer.BALANCE);
        // Through the walls first, faintly, so a port round the back is still to be found.
        VertexConsumer through = buffers.getBuffer(Xray.FILL);
        // Chest-like blocks use their own opaque renderers. Show their shape in the block's map colour.
        for (BlockPos at : animated) {
            BlockState state = world.getBlockState(at);
            int color = state.getMapColor(world, at).col;
            state.getShape(world, at).forAllBoxes((x0, y0, z0, x1, y1, z1) ->
                fill(pose, through, new AABB(x0, y0, z0, x1, y1, z1).move(at), color, SHELL_ALPHA * 0.5f));
        }
        wiring.render(pose, through, 0.34f);
        for (Mark mark : marks.values()) {
            fill(pose, through, plug(mark, false), ShipLook.typeColor(mark.port().type()), 0.16f);
        }
        balance.filter(found -> showBalance).ifPresent(found -> fill(pose, through,
            new AABB(found.centre(), found.centre()).inflate(0.3), ShipLook.BALANCE, 0.95f));
        // A refused place is usually inside the ship, where the rooms would meet; it shows through the walls.
        if (showRefused) {
            for (BoundingBox box : refused) {
                fill(pose, through, AABB.of(box).inflate(0.01), ShipLook.CLASH, 0.3f);
            }
        }
        for (Zone zone : zones) {
            AABB box = AABB.of(zone.box());
            fill(pose, through, new AABB(box.minX + .04, box.maxY + .02, box.minZ + .04, box.maxX - .04,
                box.maxY + .06, box.maxZ - .04), zone.color(), zone.alpha());
        }
        for (var entry : handles.entrySet()) {
            drawHandle(pose, through, entry.getKey(), entry.getValue(), hoveredHandle()
                .filter(entry.getValue()::equals).isPresent() || entry.getValue().equals(dragging));
        }

        VertexConsumer solid = buffers.getBuffer(RenderType.debugFilledBox());
        motion.draw(pose, solid);
        wiring.render(pose, solid, 0.9f);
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

        if (!ghost.isEmpty()) {
            drawGhost(pose, buffers.getBuffer(Xray.GHOST));
        }

        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        ground(pose, lines);
        for (Mark mark : marks.values()) {
            boolean over = under.filter(mark::equals).isPresent();
            int edge = chosen(mark) ? ShipLook.PICKED : over ? 0xFFFFFF : 0x15181C;
            outline(pose, lines, plug(mark, chosen(mark) || over).inflate(0.01), edge);
        }

        VertexConsumer cross = buffers.getBuffer(Xray.LINES);
        picked.ifPresent(box -> outline(pose, cross, AABB.of(box).inflate(0.03), ShipLook.PICKED));
        if (dragging != null) {
            outline(pose, cross, AABB.of(dragged(dragging, resizeSteps())).inflate(0.05), 0xFFFFFF);
        }
        if (!ghost.isEmpty()) {
            BoundingBox.encapsulatingPositions(ghost.keySet()).ifPresent(box ->
                outline(pose, cross, AABB.of(box).inflate(0.04), ghostFits ? ShipLook.GOOD : ShipLook.CLASH));
        }
        if (showRefused) {
            for (BoundingBox box : refused) {
                outline(pose, cross, AABB.of(box).inflate(0.02), ShipLook.CLASH);
            }
        }
        balance.filter(found -> showBalance).ifPresent(found -> {
            Vec3 at = found.centre();
            outline(pose, cross, new AABB(at.x - 1.6, at.y, at.z, at.x + 1.6, at.y, at.z), ShipLook.BALANCE);
            outline(pose, cross, new AABB(at.x, at.y - 1.6, at.z, at.x, at.y + 1.6, at.z), ShipLook.BALANCE);
            outline(pose, cross, new AABB(at.x, at.y, at.z - 1.6, at.x, at.y, at.z + 1.6), ShipLook.BALANCE);
        });
    }

    /** The box a handle's drag would leave: moved along its way, or grown on that side. */
    static BoundingBox dragged(Handle handle, int steps) {
        BoundingBox box = handle.box();
        var normal = handle.way().getNormal();
        if (handle.grip() == Grip.MOVE) {
            return box.moved(normal.getX() * steps, normal.getY() * steps, normal.getZ() * steps);
        }
        boolean positive = handle.way().getAxisDirection() == Direction.AxisDirection.POSITIVE;
        int x0 = box.minX();
        int y0 = box.minY();
        int z0 = box.minZ();
        int x1 = box.maxX();
        int y1 = box.maxY();
        int z1 = box.maxZ();
        switch (handle.way().getAxis()) {
            case X -> {
                if (positive) {
                    x1 = Math.max(x0, x1 + steps);
                } else {
                    x0 = Math.min(x1, x0 - steps);
                }
            }
            case Y -> {
                if (positive) {
                    y1 = Math.max(y0, y1 + steps);
                } else {
                    y0 = Math.min(y1, y0 - steps);
                }
            }
            case Z -> {
                if (positive) {
                    z1 = Math.max(z0, z1 + steps);
                } else {
                    z0 = Math.min(z1, z0 - steps);
                }
            }
        }
        return new BoundingBox(x0, y0, z0, x1, y1, z1);
    }

    // An arrow from the box's face out to its cell, or a square knob standing on the face, in the axis's colour.
    private void drawHandle(PoseStack pose, VertexConsumer through, BlockPos at, Handle handle, boolean lit) {
        int color = lit ? ShipLook.PICKED : switch (handle.way().getAxis()) {
            case X -> AXIS_X;
            case Y -> AXIS_Y;
            case Z -> AXIS_Z;
        };
        Vec3 tip = Vec3.atCenterOf(at);
        var normal = handle.way().getNormal();
        Vec3 way = new Vec3(normal.getX(), normal.getY(), normal.getZ());
        if (handle.grip() == Grip.SIZE) {
            // Bigger on a big box, so a district's edge knob is still seen from where the whole district is.
            BoundingBox box = handle.box();
            double scale = Mth.clamp(Math.max(box.getXSpan(), box.getZSpan()) / 24.0, 1, 3);
            double thin = 0.14 * scale;
            double wide = (lit ? 0.46 : 0.38) * scale;
            Vec3 half = new Vec3(way.x != 0 ? thin : wide, way.y != 0 ? thin : wide, way.z != 0 ? thin : wide);
            Vec3 knob = tip.subtract(way.scale(0.3));
            fill(pose, through, new AABB(knob.subtract(half), knob.add(half)).inflate(0.06 * scale), 0x101418, 0.7f);
            fill(pose, through, new AABB(knob.subtract(half), knob.add(half)), color, 0.95f);
            return;
        }
        Vec3 base = tip.subtract(way.scale(2.2));
        double shaft = lit ? 0.11 : 0.08;
        Vec3 thick = new Vec3(way.x != 0 ? 0 : shaft, way.y != 0 ? 0 : shaft, way.z != 0 ? 0 : shaft);
        fill(pose, through, new AABB(base.subtract(thick), tip.subtract(way.scale(0.2)).add(thick)), color, 0.95f);
        double head = lit ? 0.4 : 0.32;
        for (int step = 0; step < 5; step++) {
            double size = head * (1 - step / 5.0);
            Vec3 middle = tip.subtract(way.scale(0.4 - step * 0.14));
            Vec3 cross = new Vec3(way.x != 0 ? 0.08 : size, way.y != 0 ? 0.08 : size, way.z != 0 ? 0.08 : size);
            fill(pose, through, new AABB(middle.subtract(cross), middle.add(cross)), color, 0.95f);
        }
    }

    // The faces of the held cells that do not touch another, tinted by each block's map colour, or red where the
    // place is refused; tops lit, sides shaded, so the shape reads.
    private void drawGhost(PoseStack pose, VertexConsumer quads) {
        var last = pose.last();
        float alpha = ghostFits ? 0.58f : 0.55f;
        ghost.forEach((at, state) -> {
            int color = ghostFits ? lift(state.getMapColor(EmptyBlockGetter.INSTANCE, at).col) : ShipLook.CLASH;
            for (Direction face : Direction.values()) {
                if (ghost.containsKey(at.relative(face))) {
                    continue;
                }
                float shade = face == Direction.UP ? 1f : face == Direction.DOWN ? 0.55f
                    : face.getAxis() == Direction.Axis.X ? 0.8f : 0.68f;
                float r = red(color) * shade;
                float g = green(color) * shade;
                float b = blue(color) * shade;
                for (Vec3 corner : face(at, face)) {
                    quads.addVertex(last, (float) corner.x, (float) corner.y, (float) corner.z)
                        .setColor(r, g, b, alpha);
                }
            }
        });
    }

    // A map colour moved towards white, so a dark block's ghost is still seen against the sky.
    private static int lift(int color) {
        int r = (color >> 16 & 0xFF) + (255 - (color >> 16 & 0xFF)) / 4;
        int g = (color >> 8 & 0xFF) + (255 - (color >> 8 & 0xFF)) / 4;
        int b = (color & 0xFF) + (255 - (color & 0xFF)) / 4;
        return r << 16 | g << 8 | b;
    }

    private static List<Vec3> face(BlockPos at, Direction face) {
        double x0 = at.getX();
        double y0 = at.getY();
        double z0 = at.getZ();
        double x1 = x0 + 1;
        double y1 = y0 + 1;
        double z1 = z0 + 1;
        return switch (face) {
            case UP -> List.of(new Vec3(x0, y1, z0), new Vec3(x0, y1, z1), new Vec3(x1, y1, z1), new Vec3(x1, y1, z0));
            case DOWN -> List.of(new Vec3(x0, y0, z0), new Vec3(x1, y0, z0), new Vec3(x1, y0, z1), new Vec3(x0, y0, z1));
            case NORTH -> List.of(new Vec3(x0, y0, z0), new Vec3(x0, y1, z0), new Vec3(x1, y1, z0), new Vec3(x1, y0, z0));
            case SOUTH -> List.of(new Vec3(x0, y0, z1), new Vec3(x1, y0, z1), new Vec3(x1, y1, z1), new Vec3(x0, y1, z1));
            case WEST -> List.of(new Vec3(x0, y0, z0), new Vec3(x0, y0, z1), new Vec3(x0, y1, z1), new Vec3(x0, y1, z0));
            case EAST -> List.of(new Vec3(x1, y0, z0), new Vec3(x1, y1, z0), new Vec3(x1, y1, z1), new Vec3(x1, y0, z1));
        };
    }

    // A grid a block under the ship, so the view has a ground to fly over and to tell up from down by.
    private void ground(PoseStack pose, VertexConsumer lines) {
        Optional<BoundingBox> ship = extent;
        int y = groundY != null ? Math.min(groundY, ship.map(BoundingBox::minY).orElse(groundY))
            : ship.map(box -> box.minY() - 1).orElse(-1);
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

    // Solid and cutout shaders ignore or discard low alpha. Use the original model layers to select quads,
    // but submit them together to a sorted translucent batch that cannot hide the routes behind it.
    private void drawShell(PoseStack pose, VertexConsumer buffer, float partialTicks) {
        var blocks = Minecraft.getInstance().getBlockRenderer();
        var random = RandomSource.create();
        var faded = new VertexConsumerWrapper(buffer) {
            // LDLib's wrapper returns its delegate here, bypassing the multiplier on chained setColor calls.
            @Override
            public VertexConsumer addVertex(float x, float y, float z) {
                super.addVertex(x, y, z);
                return this;
            }
        };
        faded.setColorMultiplier(1f, 1f, 1f, SHELL_ALPHA);
        for (BlockPos at : shell) {
            BlockState state = world.getBlockState(at);
            var fluid = state.getFluidState();
            if (!fluid.isEmpty()) {
                // The liquid renderer emits coordinates relative to its 16-block section.
                faded.clearOffset();
                faded.addOffset(at.getX() & ~15, at.getY() & ~15, at.getZ() & ~15);
                blocks.renderLiquid(at, world, faded, state, fluid);
            }
            if (state.getRenderShape() != RenderShape.MODEL) {
                continue;
            }
            var model = blocks.getBlockModel(state);
            var data = model.getModelData(world, at, state, world.getModelData(at));
            random.setSeed(state.getSeed(at));
            for (RenderType layer : model.getRenderTypes(state, random, data)) {
                pose.pushPose();
                pose.translate(at.getX(), at.getY(), at.getZ());
                faded.clearOffset();
                motion.applyVertexConsumerWrapper(world, at, state, faded, layer, partialTicks);
                blocks.renderBatched(state, at, world, pose, faded, true, random, data, layer);
                pose.popPose();
            }
        }
    }

    // The blocks' own look: rising into place when added, and dimmed while a layer is to be read through them.
    private final class Look implements ISceneBlockRenderHook {
        @Override
        public void applyVertexConsumerWrapper(Level level, BlockPos pos, BlockState state,
                VertexConsumerWrapper vertices, RenderType layer, float partialTicks) {
            motion.applyVertexConsumerWrapper(level, pos, state, vertices, layer, partialTicks);
            if (layers.dimming() && !focus.contains(pos)) {
                vertices.setColorMultiplier(DIM, DIM * 1.04f, DIM * 1.12f, 1f);
            } else {
                vertices.setColorMultiplier(1f, 1f, 1f, 1f);
            }
        }

        @Override
        public void applyBESR(Level level, BlockPos pos, BlockEntity block, PoseStack pose, float partialTicks) {
            motion.applyBESR(level, pos, block, pose, partialTicks);
        }
    }

    /** Render types that draw over the ship's blocks rather than behind them, and the held ghost. */
    private static final class Xray extends RenderType {

        static final RenderType SHELL = create("folkways_ship_shell", DefaultVertexFormat.BLOCK,
            VertexFormat.Mode.QUADS, 65536, false, true, CompositeState.builder()
                .setLightmapState(LIGHTMAP).setTextureState(BLOCK_SHEET_MIPPED)
                .setShaderState(RENDERTYPE_TRANSLUCENT_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setWriteMaskState(COLOR_WRITE).createCompositeState(false));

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

        // Seen where nothing stands in front of it, without hiding what is behind.
        static final RenderType GHOST = create("folkways_ship_ghost", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 65536, false, true, CompositeState.builder()
                .setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL)
                .createCompositeState(false));

        private Xray(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling,
                boolean sorted, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbling, sorted, setup, clear);
        }
    }
}

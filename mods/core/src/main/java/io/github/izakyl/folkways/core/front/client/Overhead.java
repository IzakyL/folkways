package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.platform.Window;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.engine.item.HeldBook;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.lwjgl.glfw.GLFW;

/**
 * The view from above: the camera let go of the player's eyes to fly where it is steered, and the book worked
 * with the mouse from there. The player stands where they were, and still has to hold the book.
 */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class Overhead {
    public static final KeyMapping KEY = new KeyMapping("key.folkways.overhead", GLFW.GLFW_KEY_V,
        "key.categories.folkways_core.overhead");

    private static final double RISE = 12.0D;
    private static final float TILT = 45.0F;
    private static final double BLOCKS_A_SECOND = 24.0D;
    private static final double CLIMB_A_SECOND = 8.0D;
    private static final double BLOCKS_A_NOTCH = 4.0D;
    private static final float DEGREES_A_PIXEL = 0.3F;
    private static final double STAND_OFF = 20.0D;
    // How close to the window's edge, in screen pixels, the pointer pans the camera.
    private static final double EDGE = 3.0D;

    /** The game's own HUD of a body that is not being played from here. */
    private static final Set<ResourceLocation> BODY_HUD = Set.of(VanillaGuiLayers.CROSSHAIR, VanillaGuiLayers.HOTBAR,
        VanillaGuiLayers.EXPERIENCE_BAR, VanillaGuiLayers.EXPERIENCE_LEVEL, VanillaGuiLayers.PLAYER_HEALTH,
        VanillaGuiLayers.ARMOR_LEVEL, VanillaGuiLayers.FOOD_LEVEL, VanillaGuiLayers.AIR_LEVEL,
        VanillaGuiLayers.VEHICLE_HEALTH, VanillaGuiLayers.JUMP_METER, VanillaGuiLayers.SELECTED_ITEM_NAME);

    /**
     * Mods whose every HUD layer only dresses those bars, and goes with them: AppleSkin draws saturation, exhaustion
     * and what a held food would restore over the food and health bars ({@code appleskin:saturation_level} and its
     * like), and would leave them hanging over the view from above when the bars were put away.
     */
    private static final Set<String> BODY_HUD_DRESSING = Set.of("appleskin");

    /** What the camera rides: an entity of this client alone, in no level's lists. */
    private static Entity eye;

    private static Vec3 focus;
    private static Vec3 subject;
    private static Object selectedCard;
    private static final OverheadLens LENS = new OverheadLens();
    private static OverheadBackdrop backdrop;
    private static OverheadLens.Angles alignmentStart;

    public static void registerBackdrop(OverheadBackdrop map) {
        backdrop = map;
    }

    private static double aspect(Minecraft minecraft) {
        return minecraft.getWindow().getScreenWidth() / (double) Math.max(1, minecraft.getWindow().getScreenHeight());
    }

    private static double radius(Minecraft minecraft) {
        return minecraft.options.getEffectiveRenderDistance() * 16.0D;
    }

    public static Optional<OverheadLens.View> lens(Minecraft minecraft) {
        if (!on() || !LENS.active() || focus == null) {
            return Optional.empty();
        }
        return Optional.of(LENS.view(eye.position().distanceTo(focus), minecraft.options.fov().get(),
            aspect(minecraft), radius(minecraft), backdrop != null));
    }

    public static double tangent(Minecraft minecraft) {
        return lens(minecraft).map(OverheadLens.View::tangent)
            .orElseGet(() -> Math.tan(Math.toRadians(minecraft.options.fov().get()) / 2));
    }

    public static Vec3 virtualPosition(Minecraft minecraft, Camera camera) {
        return lens(minecraft).map(view -> camera.getPosition().subtract(new Vec3(camera.getLookVector()).scale(view.retreat())))
            .orElseGet(camera::getPosition);
    }

    public static double span(Minecraft minecraft, double distance) {
        return lens(minecraft).map(OverheadLens.View::span).orElseGet(() -> distance * tangent(minecraft));
    }

    static void drawBackdrop(GuiGraphics graphics, float partialTick) {
        if (backdrop != null) {
            lens(Minecraft.getInstance()).filter(view -> view.mapAlpha() > 0).ifPresent(view ->
                backdrop.draw(graphics, focus, graphics.guiHeight() / (2 * view.span()), (float) view.mapAlpha(), partialTick));
        }
    }

    static boolean aligning() {
        return lens(Minecraft.getInstance()).map(view -> view.mapAlpha() > 0).orElse(false);
    }

    private static void align(Minecraft minecraft) {
        var view = lens(minecraft);
        if (view.isEmpty() || view.get().mapAlpha() <= 0 || backdrop == null) {
            if (alignmentStart != null && focus != null) {
                // Out of the map at once, as the zoom bar can leave it, the camera turns all the way back.
                double distance = eye.position().distanceTo(focus);
                place(focus.subtract(Vec3.directionFromRotation(alignmentStart.pitch(), alignmentStart.yaw())
                    .normalize().scale(distance)), alignmentStart.yaw(), alignmentStart.pitch());
            }
            alignmentStart = null;
            return;
        }
        if (alignmentStart == null) {
            alignmentStart = new OverheadLens.Angles(eye.getYRot(), eye.getXRot());
        }
        var target = backdrop.angles(focus);
        float alpha = (float) view.get().mapAlpha();
        float yaw = Mth.rotLerp(alpha, alignmentStart.yaw(), target.yaw());
        float pitch = Mth.lerp(alpha, alignmentStart.pitch(), target.pitch());
        double distance = eye.position().distanceTo(focus);
        place(focus.subtract(Vec3.directionFromRotation(pitch, yaw).normalize().scale(distance)), yaw, pitch);
    }

    public record CameraState(
        Vec3 position,
        Optional<Vec3> focus,
        float yaw,
        float pitch,
        Optional<ResourceLocation> tool) {
    }

    /** A read-only observation of the local camera; it owns no resident or server command. */
    public static Optional<CameraState> camera() {
        return eye == null
            ? Optional.empty()
            : Optional.of(
            new CameraState(
            eye.position(),
            Optional.ofNullable(focus),
            eye.getYRot(),
            eye.getXRot(),
            OverheadTools.selected().map(OverheadTools.Tool::id)));
    }

    /** Whether tools may currently interact with this view, rather than a book page or another screen. */
    public static boolean activeScreen() {
        return on() && Minecraft.getInstance().screen instanceof OverheadScreen;
    }

    public record Ray(Vec3 origin, Vec3 direction) {
    }

    /** A read-only world ray through a GUI pixel, using the same view as the book's pointer. */
    public static Optional<Ray> screenRay(double mouseX, double mouseY) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!activeScreen()) {
            return Optional.empty();
        }
        return Optional.of(projection(minecraft).ray(mouseX, mouseY));
    }

    private Overhead() {
    }

    static boolean on() {
        return eye != null;
    }

    /** Keeps vanilla body position updates running only while this view owns the local player's camera. */
    public static boolean sendsPlayerPosition(LocalPlayer player) {
        Minecraft minecraft = Minecraft.getInstance();
        return eye != null && minecraft.player == player && minecraft.getCameraEntity() == eye
            && minecraft.level == eye.level();
    }

    /** Whether a screen stands between the player and the world: any but the one this view is worked through. */
    static boolean screened(Minecraft minecraft) {
        return minecraft.screen != null && !(minecraft.screen instanceof OverheadScreen);
    }

    static void toggle(Minecraft minecraft) {
        if (on()) {
            leave(minecraft);
            return;
        }
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || minecraft.screen != null
            || HeldBook.bound(player).isEmpty()) {
            return;
        }
        // It starts up behind the player, looking down at where they stand.
        Vec3 back = Vec3.directionFromRotation(0.0F, player.getYRot()).scale(-RISE);
        eye = new Marker(EntityType.MARKER, minecraft.level);
        place(player.getEyePosition().add(back.x, RISE, back.z), player.getYRot(), TILT);
        minecraft.setCameraEntity(eye);
        minecraft.setScreen(new OverheadScreen());
    }

    static void leave(Minecraft minecraft) {
        Entity left = eye;
        forget();
        if (left != null && minecraft.getCameraEntity() == left && minecraft.player != null) {
            minecraft.setCameraEntity(minecraft.player);
        }
        if (minecraft.screen instanceof OverheadScreen) {
            minecraft.setScreen(null);
        }
    }

    static void forget() {
        OverheadTools.leave();
        CardDock.DOCK.reset();
        ControlMenus.reset();
        eye = null;
        focus = null;
        subject = null;
        selectedCard = null;
        LENS.reset();
        alignmentStart = null;
    }

    static void tick(Minecraft minecraft) {
        if (!on()) {
            return;
        }
        if (minecraft.player == null || minecraft.level != eye.level() || minecraft.getCameraEntity() != eye
            || HeldBook.bound(minecraft.player).isEmpty()) {
            leave(minecraft);
            return;
        }
        // A panel opened from here takes the screen's place, and gives it back when it closes.
        if (minecraft.screen == null) {
            minecraft.setScreen(new OverheadScreen());
        }
        followSubject();
        if (focus == null) {
            acquireFocus(minecraft);
        }
        align(minecraft);
    }

    /** Changes the pivot on selection; thereafter follows the subject's movement, retaining deliberate pans. */
    private static void followSubject() {
        var card = CardDock.DOCK.shown().orElse(null);
        Vec3 next = CardDock.DOCK.subject().orElse(null);
        if (next == null) {
            subject = null;
            selectedCard = null;
            return;
        }
        if (selectedCard != card || subject == null || focus == null) {
            double distance = focus == null ? eye.position().distanceTo(next) : eye.position().distanceTo(focus);
            focus = next;
            place(focus.subtract(eye.getLookAngle().scale(Math.max(OverheadLens.NEAREST, distance))),
                eye.getYRot(), eye.getXRot());
        } else if (!next.equals(subject)) {
            Vec3 moved = next.subtract(subject);
            focus = focus.add(moved);
            place(eye.position().add(moved), eye.getYRot(), eye.getXRot());
        }
        selectedCard = card;
        subject = next;
    }

    /** The transform of the visible terrain, or of the map once it has taken over. */
    public static OverheadProjection projection(Minecraft minecraft) {
        Window window = minecraft.getWindow();
        int width = window.getGuiScaledWidth();
        int height = window.getGuiScaledHeight();
        var view = lens(minecraft);
        if (backdrop != null && view.isPresent() && view.get().mapAlpha() >= .999F && minecraft.level != null) {
            return backdrop.projection(focus, width, height, height / (2 * view.get().span()),
                minecraft.level.getMaxBuildHeight());
        }
        Camera camera = minecraft.gameRenderer.getMainCamera();
        double half = tangent(minecraft);
        return new OverheadProjection.Perspective(virtualPosition(minecraft, camera), new Vec3(camera.getLookVector()),
            new Vec3(camera.getLeftVector()), new Vec3(camera.getUpVector()), width / 2.0, height / 2.0,
            width / (2 * half * aspect(minecraft)), height / (2 * half),
            view.map(OverheadLens.View::retreat).orElse(0.0));
    }

    /** The ray under the mouse, out of the camera through the pixel the pointer is on. */
    static Aim aim(Minecraft minecraft) {
        Window window = minecraft.getWindow();
        double x = minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth();
        double y = minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight();
        Ray ray = projection(minecraft).ray(x, y);
        return new Aim(ray.origin(), ray.direction());
    }

    /**
     * Flies the camera over the ground with the walking keys, and up and down with jump and sneak, for the time
     * one frame took.
     */
    static void fly(Minecraft minecraft, double seconds) {
        if (!on()) {
            return;
        }
        double ahead;
        double aside;
        if (edgeScroll()) {
            // The pointer at the screen's edge or the arrow keys pan; W, A, S and D are left to the tools.
            Window window = minecraft.getWindow();
            long handle = window.getWindow();
            double x = minecraft.mouseHandler.xpos();
            double y = minecraft.mouseHandler.ypos();
            boolean inside = minecraft.isWindowActive() && x >= 0 && y >= 0
                && x < window.getScreenWidth() && y < window.getScreenHeight();
            ahead = (arrow(handle, GLFW.GLFW_KEY_UP) || inside && y < EDGE ? 1.0D : 0.0D)
                - (arrow(handle, GLFW.GLFW_KEY_DOWN) || inside && y >= window.getScreenHeight() - EDGE ? 1.0D : 0.0D);
            aside = (arrow(handle, GLFW.GLFW_KEY_RIGHT) || inside && x >= window.getScreenWidth() - EDGE ? 1.0D : 0.0D)
                - (arrow(handle, GLFW.GLFW_KEY_LEFT) || inside && x < EDGE ? 1.0D : 0.0D);
        } else {
            // Told from the keys' own events as well as asked of the window: a screen has the keyboard here.
            ahead = (Pressed.held(minecraft.options.keyUp) ? 1.0D : 0.0D)
                - (Pressed.held(minecraft.options.keyDown) ? 1.0D : 0.0D);
            aside = (Pressed.held(minecraft.options.keyRight) ? 1.0D : 0.0D)
                - (Pressed.held(minecraft.options.keyLeft) ? 1.0D : 0.0D);
        }
        double climb =
            (Pressed.held(minecraft.options.keyJump) ? 1.0D : 0.0D)
            - (Pressed.held(minecraft.options.keyShift)
            && !OverheadTools.selectedHandler()
            .map(OverheadTools.Handler::blocksCameraDescent)
            .orElse(false)
            ? 1.0D
            : 0.0D);
        // Keys typed into a field from above, a search or a name, do not fly the camera.
        if (OverheadScreen.typing() || ahead == 0.0D && aside == 0.0D && climb == 0.0D) {
            return;
        }
        Vec3 moved = new Vec3(0.0D, climb * CLIMB_A_SECOND * seconds, 0.0D);
        if (ahead != 0.0D || aside != 0.0D) {
            Vec3 forward = Vec3.directionFromRotation(0.0F, eye.getYRot());
            Vec3 right = new Vec3(-forward.z, 0.0D, forward.x);
            moved = moved.add(forward.scale(ahead).add(right.scale(aside)).normalize()
                .scale(BLOCKS_A_SECOND * seconds * lens(minecraft)
                    .map(view -> Math.exp(LENS.stretch())).orElse(1.0D)));
        }
        place(eye.position().add(moved), eye.getYRot(), eye.getXRot());
        if (focus != null) {
            focus = focus.add(moved);
        }
    }

    /** Whether the camera pans at the screen's edge and with the arrow keys rather than with W, A, S and D. */
    public static boolean edgeScroll() {
        return io.github.izakyl.folkways.core.FolkwaysClientConfig.edgeScrollCamera();
    }

    /**
     * Whether a key is held now, told from the keys' own events as well as asked of the window, as the view from
     * above tells it: for another view that flies its camera with the same keys while a screen has the keyboard.
     */
    public static boolean held(KeyMapping mapping) {
        return Pressed.held(mapping);
    }

    private static boolean arrow(long window, int key) {
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(window, key);
    }

    /** The zoom bar's end buttons dolly along the centre ray. */
    static void dolly(double notches) {
        dolly(notches, null);
    }

    static void dolly(double notches, double mouseX, double mouseY) {
        if (on()) {
            dolly(notches, projection(Minecraft.getInstance()).ray(mouseX, mouseY));
        }
    }

    private static void dolly(double notches, Ray pointer) {
        if (!on() || notches == 0) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        followSubject();
        boolean lensBefore = LENS.active();
        if (focus == null) {
            acquireFocus(minecraft);
        }
        double base = minecraft.options.fov().get();
        double aspect = aspect(minecraft);
        double radius = radius(minecraft);
        double limit = OverheadLens.dollyLimit(base, aspect, radius);
        if (!lensBefore && subject != null) {
            focusSubject();
        }
        double distance = eye.position().distanceTo(focus);
        if (lensBefore) {
            notches = -LENS.zoom(-notches, distance, base, aspect, radius, mapSpanLimit(minecraft, focus));
            if (!LENS.active()) {
                align(minecraft);
            }
            pointer = null;
        }
        if (!LENS.active() && notches != 0) {
            boolean anchored = pointer != null && subject == null;
            Vec3 direction = anchored ? pointer.direction() : eye.getLookAngle();
            Optional<Vec3> target = anchored ? terrainHit(minecraft, eye.position(), direction) : Optional.of(focus);
            double targetDistance = target.map(eye.position()::distanceTo).orElse(distance);
            double step = notches * BLOCKS_A_NOTCH;
            double movement = step;
            if (step > 0 && target.isPresent()) {
                movement = Math.min(step, Math.max(0, targetDistance - OverheadLens.NEAREST));
            } else if (step < 0) {
                movement = Math.max(step, -Math.max(0, limit - targetDistance));
            }
            place(eye.position().add(direction.scale(movement)), eye.getYRot(), eye.getXRot());
            if (anchored) {
                acquireFocus(minecraft);
            }
            if (step < movement) {
                double physical = eye.position().distanceTo(focus);
                float pitch = Math.max(eye.getXRot(), OverheadLens.MIN_LENS_PITCH);
                place(focus.subtract(Vec3.directionFromRotation(pitch, eye.getYRot()).scale(physical)),
                    eye.getYRot(), pitch);
                LENS.zoom((movement - step) / BLOCKS_A_NOTCH, physical, base, aspect, radius,
                    mapSpanLimit(minecraft, focus));
            }
        }
        zoomed(minecraft, lensBefore);
    }

    private static void zoomed(Minecraft minecraft, boolean lensBefore) {
        align(minecraft);
        if (lensBefore || LENS.active()) {
            // The game picks the sections it draws again only when the camera moves or turns; the lens widens what
            // the camera sees without moving it.
            minecraft.levelRenderer.needsUpdate();
        }
    }

    private static double mapSpanLimit(Minecraft minecraft, Vec3 at) {
        return backdrop == null ? 0 : minecraft.getWindow().getGuiScaledHeight() / (2 * backdrop.minimumZoom(at));
    }

    /** Whether there is a map to hand over to, past the lens's flattening. */
    static boolean mapped() {
        return backdrop != null;
    }

    /** Where the zoom bar's stretches end for this window and render distance: the dolly's, then the flattening. */
    static OverheadLens.Stops zoomStops(Minecraft minecraft) {
        Vec3 at = looksAt(minecraft).orElse(Vec3.ZERO);
        return OverheadLens.stops(minecraft.options.fov().get(), aspect(minecraft), radius(minecraft),
            mapSpanLimit(minecraft, at));
    }

    /** Where the view stands on the zoom bar, from 0 nearest to 1 farthest; empty while it is closed. */
    static OptionalDouble zoom(Minecraft minecraft) {
        Optional<Vec3> at = looksAt(minecraft);
        if (at.isEmpty()) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(OverheadLens.position(eye.position().distanceTo(at.get()), LENS.stretch(),
            minecraft.options.fov().get(), aspect(minecraft), radius(minecraft), mapSpanLimit(minecraft, at.get())));
    }

    /**
     * Stands the view at {@code position} on the zoom bar, as the wheel would have rolled it there: the camera along
     * its line of sight up to the dolly's limit, the lens past it.
     */
    static void zoomTo(double position) {
        if (!on()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        followSubject();
        boolean lensBefore = LENS.active();
        if (focus == null) {
            acquireFocus(minecraft);
        }
        double base = minecraft.options.fov().get();
        double aspect = aspect(minecraft);
        double radius = radius(minecraft);
        double mapSpanLimit = mapSpanLimit(minecraft, focus);
        OverheadLens.Setting setting = OverheadLens.setting(position, eye.position().distanceTo(focus), base, aspect,
            radius, mapSpanLimit);
        // The bar explicitly requests the tabletop/map: tip a shallow view down before stretching,
        // then use the normal map alignment through the handoff.
        float pitch = !lensBefore && setting.stretch() > 0
            ? Math.max(eye.getXRot(), OverheadLens.MIN_LENS_PITCH) : eye.getXRot();
        place(focus.subtract(Vec3.directionFromRotation(pitch, eye.getYRot()).scale(setting.distance())),
            eye.getYRot(), pitch);
        LENS.stretchTo(setting.stretch(), setting.distance(), base, aspect, radius, mapSpanLimit);
        zoomed(minecraft, lensBefore);
    }

    /**
     * Opens the view from above looking at the spot, putting away the screen in front of it (the book, a card's
     * window); from the view already open it only looks there. False when the view cannot be opened now.
     */
    public static boolean show(Minecraft minecraft, Vec3 spot) {
        LocalPlayer player = minecraft.player;
        if (player == null || HeldBook.bound(player).isEmpty()) {
            return false;
        }
        if (minecraft.screen != null && !(minecraft.screen instanceof OverheadScreen)) {
            if (player.containerMenu != player.inventoryMenu) {
                player.closeContainer();
            }
            minecraft.setScreen(null);
        }
        if (!on()) {
            toggle(minecraft);
        } else if (!(minecraft.screen instanceof OverheadScreen)) {
            minecraft.setScreen(new OverheadScreen());
        }
        if (!activeScreen()) {
            return false;
        }
        lookAt(spot);
        return true;
    }

    /** Brings the camera, turned as it is, to where the spot is in the middle of its view. */
    public static void lookAt(Vec3 spot) {
        if (on()) {
            place(spot.subtract(eye.getLookAngle().scale(STAND_OFF)), eye.getYRot(), eye.getXRot());
            LENS.reset();
            alignmentStart = null;
            focus = spot;
        }
    }

    /** Refresh once at the start of a gesture, then keep this actual pivot for the entire drag. */
    static void beginOrbitDrag(Minecraft minecraft, boolean orbit) {
        if (!on()) {
            return;
        }
        followSubject();
        if (!LENS.active()) {
            if (subject == null) {
                acquireFocus(minecraft);
            } else if (orbit) {
                focusSubject();
            }
        }
    }

    /** Re-aim at the selected subject after a deliberate pan, before orbiting or dollying towards it. */
    private static void focusSubject() {
        if (subject.equals(focus)) {
            return;
        }
        Vec3 direction = subject.subtract(eye.position());
        if (direction.lengthSqr() > 0) {
            float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
            float pitch = (float) Math.toDegrees(Math.atan2(-direction.y, direction.horizontalDistance()));
            place(eye.position(), yaw, pitch);
        }
        focus = subject;
    }

    private static void acquireFocus(Minecraft minecraft) {
        focus = centre(minecraft);
    }

    /**
     * What the middle of the view looks at: the camera's pivot, or the ground or block its centre ray meets.
     * Empty while the view is closed.
     */
    public static Optional<Vec3> looksAt(Minecraft minecraft) {
        if (!on()) {
            return Optional.empty();
        }
        return Optional.of(focus != null ? focus : centre(minecraft));
    }

    private static Vec3 centre(Minecraft minecraft) {
        Vec3 from = eye.position();
        Vec3 look = eye.getLookAngle();
        var hit = terrainHit(minecraft, from, look);
        if (hit.isPresent() && hit.get().distanceToSqr(from) >= .25) {
            return hit.get();
        }
        // Empty sky or unloaded terrain has no surface hit. Use the player's ground plane when it
        // lies in front of this view, otherwise a finite point along the current centre ray.
        double ground = minecraft.player == null ? from.y - RISE : minecraft.player.getY();
        double distance = Math.abs(look.y) < .01 ? STAND_OFF : (ground - from.y) / look.y;
        if (!Double.isFinite(distance) || distance < 2 || distance > 128) {
            distance = STAND_OFF;
        }
        return from.add(look.scale(distance));
    }

    private static Optional<Vec3> terrainHit(Minecraft minecraft, Vec3 from, Vec3 look) {
        if (minecraft.level == null) {
            return Optional.empty();
        }
        var hit =
            minecraft.level.clip(
            new ClipContext(
            from,
            from.add(look.scale(128)),
            ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE,
            minecraft.player));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return Optional.empty();
        }
        // A ship hit is in storage coordinates. Orbit and zoom both pivot in the visible world.
        return Optional.of(WorldSpaces.containing(minecraft.level, hit.getBlockPos())
            .map(frame -> frame.toWorld(hit.getLocation().subtract(Vec3.atLowerCornerOf(frame.storageOrigin()))))
            .orElse(hit.getLocation()));
    }

    static void pan(Minecraft minecraft, double dragX, double dragY) {
        if (!on()) {
            return;
        }
        if (focus == null) {
            acquireFocus(minecraft);
        }
        double perPixel =
            2
            * span(minecraft, eye.position().distanceTo(focus))
            / Math.max(1, minecraft.getWindow().getGuiScaledHeight());
        Vec3 forward = Vec3.directionFromRotation(0, eye.getYRot());
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        double slope = Math.max(.25, Math.abs(Math.sin(Math.toRadians(eye.getXRot()))));
        Vec3 moved = right.scale(-dragX * perPixel).add(forward.scale(dragY * perPixel / slope));
        place(eye.position().add(moved), eye.getYRot(), eye.getXRot());
        focus = focus.add(moved);
    }

    static void orbit(double dragX, double dragY) {
        if (!on() || focus == null || aligning()) {
            return;
        }
        double distance = eye.position().distanceTo(focus);
        float yaw = eye.getYRot() + (float) dragX * DEGREES_A_PIXEL;
        float pitch = Mth.clamp(eye.getXRot() + (float) dragY * DEGREES_A_PIXEL, 10, 85);
        place(focus.subtract(Vec3.directionFromRotation(pitch, yaw).normalize().scale(distance)), yaw, pitch);
    }

    // Set down whole, with nothing left to ease in from: it is moved by the frame, not by the tick.
    private static void place(Vec3 at, float yaw, float pitch) {
        eye.moveTo(at.x, at.y, at.z, yaw, pitch);
        eye.setOldPosAndRot();
    }

    // The game still draws for a player looking out of their own eyes: the hand, their HUD, the block in reach.

    @SubscribeEvent
    public static void onHand(RenderHandEvent event) {
        if (on()) {
            event.setCanceled(true);
        }
    }

    /** Whether a HUD layer belongs to the body the view from above leaves behind, and is put away with it. */
    static boolean bodyHud(ResourceLocation layer) {
        return BODY_HUD.contains(layer) || BODY_HUD_DRESSING.contains(layer.getNamespace());
    }

    @SubscribeEvent
    public static void onLayer(RenderGuiLayerEvent.Pre event) {
        if (on() && bodyHud(event.getName())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onOutline(RenderHighlightEvent.Block event) {
        if (on()) {
            event.setCanceled(true);
        }
    }
}

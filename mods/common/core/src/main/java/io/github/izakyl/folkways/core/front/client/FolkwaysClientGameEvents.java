package io.github.izakyl.folkways.core.front.client;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.front.api.ui.ModeOverlays;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.engine.item.HeldBook;
import io.github.izakyl.folkways.core.front.engine.net.ToggleColonyMemberPacket;
import io.github.izakyl.folkways.core.front.engine.net.ToggleColonyResidentPacket;
import io.github.izakyl.folkways.core.front.engine.net.UseBookPacket;
import io.github.izakyl.folkways.core.front.engine.net.ZoneSnapshot;
import io.github.izakyl.folkways.core.front.ui.screen.Desk;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

public final class FolkwaysClientGameEvents {
    public static final KeyMapping FIELD_KEY = new KeyMapping("key.folkways.field_overlay", GLFW.GLFW_KEY_F8,
        "key.categories.folkways");
    private static boolean modifierDown;
    private static boolean alternateDown;

    private FolkwaysClientGameEvents() {
    }

    static boolean closeWindow(Screen screen, int key, int scanCode) {
        ModularUI ui = ModularUI.of(screen);
        if (Minecraft.getInstance().player == null || ui == null) {
            return false;
        }
        return key == GLFW.GLFW_KEY_ESCAPE ? Desk.closeTopmost(ui) || Desk.asksToLeave(ui)
            : leaves(ui, key, scanCode) && Desk.asksToLeave(ui);
    }

    // The inventory key closes the book as well, unless it is a letter being typed.
    private static boolean leaves(ModularUI ui, int key, int scanCode) {
        return !(ui.getFocusedElement() instanceof TextField)
            && Minecraft.getInstance().options.keyInventory.matches(key, scanCode);
    }

    public static void onKey(int key, int scanCode, int action) {
        boolean modifier = key == InputConstants.KEY_LCONTROL
            || key == InputConstants.KEY_RCONTROL
            || (Minecraft.ON_OSX && (key == GLFW.GLFW_KEY_LEFT_SUPER
                || key == GLFW.GLFW_KEY_RIGHT_SUPER));
        if (modifier) {
            modifierDown = action != InputConstants.RELEASE;
        }
        if (action == InputConstants.PRESS && Overhead.KEY.matches(key, scanCode)) {
            Overhead.toggle(Minecraft.getInstance());
        }
        if (action == InputConstants.PRESS && FIELD_KEY.matches(key, scanCode)
                && Minecraft.getInstance().screen == null) {
            ColonyLookState.cycleField();
        }
        if (key == InputConstants.KEY_LALT || key == InputConstants.KEY_RALT) {
            alternateDown = action != InputConstants.RELEASE;
        }
        // In the player's own eyes Backspace takes back the last point or corner of what the book is drawing.
        Minecraft minecraft = Minecraft.getInstance();
        if (action != InputConstants.RELEASE && key == InputConstants.KEY_BACKSPACE
                && minecraft.screen == null && minecraft.player != null
                && HeldBook.bound(minecraft.player).isPresent() && BookTools.drafting()) {
            BookTools.undo();
        }
    }

    /** Escape in the player's own eyes lets go of what the book is drawing before it pauses the game. */
    public static boolean dropBeforePause(Screen screen) {
        Minecraft minecraft = Minecraft.getInstance();
        if (screen instanceof PauseScreen && minecraft.screen == null && !Overhead.on()
                && minecraft.player != null && HeldBook.bound(minecraft.player).isPresent()
                && BookTools.drafting()) {
            BookTools.drop();
            Draft.say(Component.translatable("folkways.zone.dropped"));
            return true;
        }
        return false;
    }

    static boolean modifierDown() {
        return modifierDown;
    }

    static boolean alternateDown() {
        return alternateDown;
    }

    /** The sneak key as a modifier for the book; from above it only takes the camera down, and modifies nothing. */
    static boolean sneakDown(Player player) {
        return !Overhead.on() && player.isShiftKeyDown();
    }

    static void onLoggingOut() {
        modifierDown = false;
        alternateDown = false;
        Overhead.forget();
        OverheadTools.reset();
        BookTools.reset();
        ModeOverlays.reset();
        ShapePreview.clear();
        ShapePreview.showConfirmation(List.of());
        HeldPlacement.clear();
        CurrentColony.forgetOnClient();
    }

    static void onClientTick() {
        Overhead.tick(Minecraft.getInstance());
        CardDock.DOCK.tick();
        ControlMenus.tick();
        Minecraft minecraft = Minecraft.getInstance();
        Optional<UUID> colony = minecraft.player == null ? Optional.empty()
            : HeldBook.bound(minecraft.player).map(HeldBook::colonyId);
        OverheadTools.marks().forEach(marks -> marks.tick(colony));
        ColonyHighlightState.tick();
        ZoneSelection.tick();
        PathSelection.tick();
        ShapePreview.tick();
        HeldPlacement.tick();
        ColonyLookState.tick();
        ColonyDebugState.tick();
    }

    public static boolean mouseButton(int button, int action) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.screen == null && minecraft.player != null
            && action == InputConstants.PRESS && button == InputConstants.MOUSE_BUTTON_LEFT
            && click(minecraft);
    }

    /** The book's left click on whatever is aimed at, by the gesture the book is turned to. */
    static boolean click(Minecraft minecraft) {
        Optional<HeldBook> book = HeldBook.bound(minecraft.player);
        if (book.isEmpty()) {
            return false;
        }
        if (Overhead.on() && OverheadTools.selected().isPresent()) {
            return true;
        }
        // A shape held to be set down takes the click, whatever the book has picked.
        if (HeldPlacement.holding()) {
            return HeldPlacement.handleLeftClick();
        }
        return switch (BookTools.gesture()) {
            case POINT -> (Overhead.on() || !ClientEvents.panelHandles(minecraft, false))
                && toggleMember(minecraft, book.get());
            case BOX -> ZoneSelection.handleLeftClick();
            case LINE -> PathSelection.handleLeftClick();
        };
    }

    /** The book used from the view from above, where the game's own use key does not reach it. */
    static boolean use(Minecraft minecraft) {
        Optional<HeldBook> book = HeldBook.bound(minecraft.player);
        if (book.isEmpty()) {
            return false;
        }
        if (Overhead.on() && OverheadTools.selected().isPresent()) {
            OverheadTools.selected().orElseThrow().open().run();
            return true;
        }
        useBook(minecraft, book.get());
        return true;
    }

    /**
     * A whole shape drawn is handed over, asking what it becomes; otherwise a resident the book is aimed at opens on
     * its window, what else the colony holds there on its card, and anything else opens the colony's panel. A shape half drawn keeps the use key.
     */
    static void useBook(Minecraft minecraft, HeldBook book) {
        if (BookTools.hand() || BookTools.justHanded()) {
            return;
        }
        if (BookTools.drafting()) {
            return;
        }
        Aim aim = Aim.of(minecraft.player);
        Optional<Integer> entity = aim.entity(minecraft.player).map(hit -> hit.getEntity().getId());
        Optional<BlockPos> block = aim.block(minecraft.player).map(hit -> hit.getBlockPos().immutable());
        Optional<UUID> holding = ZoneSelection.aimedZone(minecraft.player).map(ZoneSnapshot::id)
            .or(() -> PathSelection.aimedPath(minecraft));
        Packets.sendToServer(new UseBookPacket(book.colonyId(), entity, block, holding));
    }

    private static boolean toggleMember(Minecraft minecraft, HeldBook book) {
        Aim aim = Aim.of(minecraft.player);
        Optional<EntityHitResult> entity = aim.entity(minecraft.player);
        if (entity.isPresent()) {
            Packets.sendToServer(
                new ToggleColonyResidentPacket(book.colonyId(), entity.get().getEntity().getId()));
            return true;
        }
        Optional<BlockHitResult> hit = aim.block(minecraft.player);
        if (hit.isEmpty()) {
            return false;
        }
        Packets.sendToServer(
            new ToggleColonyMemberPacket(book.colonyId(), hit.get().getBlockPos().immutable()));
        return true;
    }

    // Leave the interaction to the game if the held book does not claim it.
    static Optional<HeldBook> bookForUse(Minecraft minecraft, InteractionHand hand) {
        if (minecraft.screen != null || minecraft.player == null) {
            return Optional.empty();
        }
        return HeldBook.bound(minecraft.player).filter(book -> book.hand() == hand
            && (Overhead.on() || BookTools.drafting() || HeldPlacement.holding() || !ClientEvents.panelHandles(minecraft, true)));
    }

    public static boolean mouseScroll(double delta) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.screen == null && minecraft.player != null && delta != 0.0D
            && (ColonyDebugState.scroll(delta) || scroll(minecraft, delta));
    }

    /** The wheel turned with the book in hand: with sneak it turns the gesture, with the other keys it adjusts. */
    static boolean scroll(Minecraft minecraft, double delta) {
        Optional<HeldBook> book = HeldBook.any(minecraft.player);
        if (book.isEmpty()) {
            return false;
        }
        if (Overhead.on() && OverheadTools.selected().isPresent()) {
            return false;
        }
        if (book.get().colonyId() == null) {
            return false;
        }
        if (sneakDown(minecraft.player)) {
            // The wheel turned down turns the book on to its next gesture, as it walks on along the hotbar.
            BookTools.cycleGesture(delta < 0.0D ? 1 : -1);
            return true;
        }
        if (!(modifierDown || alternateDown)) {
            return false;
        }
        if (HeldPlacement.holding()) {
            return HeldPlacement.handleScroll(delta, modifierDown, alternateDown);
        }
        return switch (BookTools.gesture()) {
            case POINT -> false;
            case BOX -> ZoneSelection.handleScroll(delta);
            case LINE -> PathSelection.handleScroll(delta);
        };
    }

    // Draw the cards before the translucent fills write depth and obscure them.
    static void render(OverlayFrame frame, Frustum frustum, Matrix4f view, Matrix4f projection) {
        ToolOverlay.render(frame);
        ColonyHighlightState.queueCards(frame);
        ColonyDebugState.render(frame);
        ResidentCards.render(frame, frustum);
        // A standing card is laid first: the world's cards it covers give way to it.
        CardDock.DOCK.stand(Minecraft.getInstance(), frame.camera(), view, projection, frame.partialTick());
        WorldText.collect(frame, frustum);
        WorldCards.flush(Minecraft.getInstance(), frame.poseStack(), frame.camera());
        // The menus follow the marks just placed.
        ControlMenus.lay(Minecraft.getInstance());
        ColonyLookState.renderField(frame);
        PathSelection.render(frame);
        ShapePreview.render(frame);
        HeldPlacement.render(frame);
        ColonyHighlightState.render(frame);
        AimCursor.render(frame);
    }
}

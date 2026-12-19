package io.github.izakyl.folkways.core.front.api.ui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector2f;

/**
 * The world-anchored card in the view from above: one at a time, whatever was picked there, a resident, a
 * district, or the inspector of a shape being handed over. A facility's card stands beside the facility,
 * where the command view shows it ({@link Content#stands}). It stands beside the world rather than over it,
 * so the camera stays where it is and the world can still be worked. The book and the window over the game in the
 * player's own eyes are the card's other hosts.
 */
@OnlyIn(Dist.CLIENT)
public final class Dock {
    /** How wide the dock is, whatever it shows: a card wraps to it rather than widening it. */
    public static final float WIDTH = 230;

    /** What the dock shows: its title, a body it draws once and keeps up to date itself, and how tall it would be. */
    public interface Content {
        Component title();

        /** Drawn once, when the content is shown; it changes its own children afterwards. */
        UIElement body();

        /** How tall the body would like to be; the dock keeps within the room it has. */
        default float height() {
            return 160;
        }

        /** What stands in the dock's title bar beside its close button, asked once the body is drawn. */
        default List<UIElement> titleActions() {
            return List.of();
        }

        /** What the button that opens the same thing in the book does, if the book has a place for it. */
        default Optional<Runnable> inBook() {
            return Optional.empty();
        }

        /** Every client tick while it is shown. */
        default void tick() {
        }

        /** False once there is nothing left to show, which closes the dock. */
        default boolean alive() {
            return true;
        }

        /** It was put away: closed, or another shown in its place. */
        default void closed() {
        }

        /** Whether it is the inspector of a shape being handed over, which Escape lets go of with the dock. */
        default boolean inspects() {
            return false;
        }

        /** Whether it is this facility's card. */
        default boolean shows(UUID facility) {
            return false;
        }

        /**
         * Whether it stands in the world beside what it is of, on a see-through plate as the world's own cards do,
         * rather than in the dock. A facility's card does.
         */
        default boolean standing() {
            return true;
        }

        /** How wide a standing content would like to be, frame included; it never stands wider than the dock. */
        default float width() {
            return WIDTH;
        }

        /** Whether it is drawn small, with a slim title, as a facility's card standing in the world is. */
        default boolean compact() {
            return false;
        }

        /** Where a standing content stands, asked every frame; empty while that is not known, which hides it. */
        default Optional<Spot> stands() {
            return Optional.empty();
        }
    }

    /**
     * A point in the level's storage coordinates, {@code at}, and the stored block it is carried with when that block
     * is on a moving structure, {@code site}.
     */
    public record Spot(BlockPos site, Vec3 at) {
    }

    /** Finds what to show for a spot clicked from above when the server holds nothing there, such as a district. */
    @FunctionalInterface
    public interface Picker {
        Optional<Content> pick(BlockHitResult hit);
    }

    /** What the view from above installs. */
    public interface Host {
        boolean show(Content content);

        void close(Content content);

        Optional<Content> shown();

        UIElement desk();

        Optional<Vector2f> project(Spot spot);
    }

    /** What selects a facility in the mode that works it, and shows its card there; installed by the command view. */
    @FunctionalInterface
    public interface Commander {
        /** False when the facility is not one that mode works, or the mode cannot take it now. */
        boolean command(UUID facility);
    }

    private static final List<Picker> PICKERS = new CopyOnWriteArrayList<>();
    private static final List<Picker> CLAIMS = new CopyOnWriteArrayList<>();
    private static Host host;
    private static Commander commander = facility -> false;

    private Dock() {
    }

    public static void install(Host installed) {
        host = installed;
    }

    /** Asked in order when a click from above finds nothing the server holds. Install during client setup. */
    public static void register(Picker picker) {
        PICKERS.add(picker);
    }

    public static Optional<Content> pick(BlockHitResult hit) {
        return first(PICKERS, hit);
    }

    /**
     * Asked in order before the server, when a click from above lands on a block rather than a resident: a lens that
     * shows what the ground is, such as the Rooms lens, claims the click over a facility or zone held there, which the
     * General lens still opens. Install during client setup.
     */
    public static void claim(Picker picker) {
        CLAIMS.add(picker);
    }

    public static Optional<Content> claimed(BlockHitResult hit) {
        return first(CLAIMS, hit);
    }

    private static Optional<Content> first(List<Picker> pickers, BlockHitResult hit) {
        for (Picker picker : pickers) {
            Optional<Content> found = picker.pick(hit);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    public static void commander(Commander installed) {
        commander = java.util.Objects.requireNonNull(installed);
    }

    /** Selects the facility in the mode that works it, where its card is shown; false when that mode cannot. */
    public static boolean command(UUID facility) {
        return commander.command(facility);
    }

    /** Shows the content docked, in place of what was; false when the view from above is not open to dock it in. */
    public static boolean show(Content content) {
        return host != null && host.show(content);
    }

    /** Closes the content if it is the one shown. */
    public static void close(Content content) {
        if (host != null) {
            host.close(content);
        }
    }

    public static Optional<Content> shown() {
        return host == null ? Optional.empty() : host.shown();
    }

    /** Projects a world anchor using the latest overhead frame. */
    public static Optional<Vector2f> project(Spot spot) {
        return host == null ? Optional.empty() : host.project(spot);
    }

    /** Where a picker the docked content asks for opens: the whole view, rather than the narrow dock. */
    public static Optional<UIElement> desk() {
        return host == null ? Optional.empty() : Optional.ofNullable(host.desk());
    }
}

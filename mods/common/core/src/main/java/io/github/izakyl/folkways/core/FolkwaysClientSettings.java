package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.base.ConfigBuilder;
import io.github.izakyl.folkways.core.item.api.OptionQuery.Syntax;
import java.util.function.Supplier;

public abstract class FolkwaysClientSettings {

    static final ConfigBuilder BUILDER = new ConfigBuilder();

    private static final Supplier<Boolean> INVERT_WHEEL;
    private static final Supplier<Boolean> REMEMBER_DRAWING_SETTINGS;
    private static final Supplier<Boolean> OVERLAYS_WITHOUT_BOOK;
    private static final Supplier<Boolean> EDGE_SCROLL_CAMERA;
    private static final Supplier<Syntax> ITEM_SEARCH_SYNTAX;

    static {
        BUILDER.push("book");
        INVERT_WHEEL =
            BUILDER.translation("folkways.settings.invert_wheel")
            .comment(
            "Turn the book's wheel around. Scrolling up pushes what the wheel"
            + " has hold of away from",
            "you - the reach, the face of a box, a point of a line, a blueprint"
            + " being set down - as",
            "Create's schematics do. On, scrolling up draws it in.")
            .define("invertWheel", false);
        REMEMBER_DRAWING_SETTINGS =
            BUILDER.translation("folkways.settings.remember_drawing_settings")
            .comment("Remember the last options used for each building pattern.")
            .define("rememberDrawingSettings", true);
        OVERLAYS_WITHOUT_BOOK =
            BUILDER.translation("folkways.settings.overlays_without_book")
            .comment(
            "Keep drawing the colony you act for over the world while no colony"
            + " book is in hand, whatever",
            "is held instead: its zones, paths and works marked on the ground,"
            + " and their cards, residents' too.",
            "Only shown: pointing at or changing anything still takes the book.")
            .define("overlaysWithoutBook", false);
        EDGE_SCROLL_CAMERA =
            BUILDER.translation("folkways.settings.edge_scroll_camera")
            .comment(
            "Pan the view from above by moving the pointer to the screen's edge"
            + " or with the arrow keys,",
            "as strategy games do, instead of with W, A, S and D. The keys this"
            + " frees become the RTS",
            "facility card's grid (Q W E R / A S D F).")
            .define("edgeScrollCamera", false);
        ITEM_SEARCH_SYNTAX =
            BUILDER.translation("folkways.settings.item_search_syntax")
            .comment("Which viewer's search syntax to use in pickers. Saved item rules are unaffected.")
            .defineEnum("itemSearchSyntax", Syntax.JEI);
        BUILDER.pop();
        BUILDER.finish();
    }

    FolkwaysClientSettings() {
    }

    public static boolean invertWheel() {
        return INVERT_WHEEL.get();
    }

    public static void invertWheel(boolean on) {
        BUILDER.save(INVERT_WHEEL, on);
    }

    public static boolean rememberDrawingSettings() {
        return REMEMBER_DRAWING_SETTINGS.get();
    }

    public static void rememberDrawingSettings(boolean on) {
        BUILDER.save(REMEMBER_DRAWING_SETTINGS, on);
    }

    /** Whether the colony stays drawn over the world with the book put away; off until the player asks. */
    public static boolean overlaysWithoutBook() {
        return BUILDER.spec().isLoaded() && OVERLAYS_WITHOUT_BOOK.get();
    }

    public static void overlaysWithoutBook(boolean on) {
        BUILDER.save(OVERLAYS_WITHOUT_BOOK, on);
    }

    /** Whether the view from above pans at the screen's edge and with the arrow keys, leaving W, A, S, D free. */
    public static boolean edgeScrollCamera() {
        return BUILDER.spec().isLoaded() && EDGE_SCROLL_CAMERA.get();
    }

    public static void edgeScrollCamera(boolean on) {
        BUILDER.save(EDGE_SCROLL_CAMERA, on);
    }

    public static Syntax itemSearchSyntax() {
        return BUILDER.spec().isLoaded() ? ITEM_SEARCH_SYNTAX.get() : Syntax.JEI;
    }

    public static void itemSearchSyntax(Syntax syntax) {
        BUILDER.save(ITEM_SEARCH_SYNTAX, syntax);
    }

    /** A turn of the wheel as a step away from the player: up pushes, unless the player turned the wheel around. */
    public static int away(int step) {
        return invertWheel() ? -step : step;
    }
}

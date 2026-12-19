package io.github.izakyl.folkways.core.front.ui.screen;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.build.BlueprintsPage;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

public final class PageKinds {

    public static final BookPage OVERVIEW = core("overview", "filled_map", "colony_panel");
    public static final BookPage CITIZENS =
        core("residents", "player_head", "residents");
    public static final BookPage METRICS = core("metrics", "chest", "colony_panel");
    public static final BookPage FACILITIES = core("facilities", "lectern", "colony_panel");
    public static final BookPage BLUEPRINTS = core("blueprints", "map", "colony_panel");
    public static final BookPage MEMBERS = core("members", "bell", "colony_panel");
    public static final BookPage LESSONS = core("lessons", "knowledge_book", "basics");
    public static final BookPage SETTINGS = core("settings", "comparator", "colony_panel");

    // Set by the Fabric source pass on versions without a Ponder release.
    private static final boolean HAS_LESSONS = true;

    /** The book's pages, in the order its navigation lists them. */
    public static final List<BookPage> CORE =
        HAS_LESSONS ? List.of(OVERVIEW, CITIZENS, METRICS, FACILITIES, BLUEPRINTS, SETTINGS, MEMBERS, LESSONS)
            : List.of(OVERVIEW, CITIZENS, METRICS, FACILITIES, BLUEPRINTS, SETTINGS, MEMBERS);

    // Listed last, under the preferences heading.
    public static final List<BookPage> TRAILING = List.of(SETTINGS, MEMBERS, LESSONS);

    public record BookPage(ResourceLocation id, String nameKey, ResourceLocation icon,
                           Optional<ResourceLocation> lesson) {
    }

    private PageKinds() {
    }

    /** The pages the book's navigation lists: its own. A module's rows reach them through its colony panel. */
    public static List<BookPage> all() {
        return CORE;
    }

    public static void verify() {
        List<ResourceLocation> seen = new ArrayList<>();
        for (BookPage kind : all()) {
            if (seen.contains(kind.id())) {
                throw new IllegalStateException("page " + kind.id() + " is declared more than once");
            }
            seen.add(kind.id());
        }
    }

    public static void registerUi(RegisteringUi event) {
        event.page(OVERVIEW.id(), OverviewPage::new);
        event.page(CITIZENS.id(), () -> Sectioned.flowing(new ResidentsPage(), ColonyPanel.Page.RESIDENTS));
        event.page(METRICS.id(), () -> new Sectioned(MetricsPage.create(), ColonyPanel.Page.STOCK));
        event.page(FACILITIES.id(), () -> new Sectioned(new FacilitiesPage(), ColonyPanel.Page.FACILITIES));
        event.page(BLUEPRINTS.id(), BlueprintsPage::new);
        event.page(MEMBERS.id(), MembersPage::new);
        if (HAS_LESSONS) {
            event.page(LESSONS.id(), LessonsPage::create);
        }
        event.page(SETTINGS.id(), SettingsPage::of);
    }

    private static BookPage core(String path, String icon, String lesson) {
        return new BookPage(id(path), "folkways.tab." + path,
            PlatformIds.vanilla(icon), Optional.of(lesson.equals("residents")
                ? PlatformIds.of("folkways_vanilla", lesson) : id(lesson)));
    }

    private static ResourceLocation id(String path) {
        return PlatformIds.of(FolkwaysCoreMod.MOD_ID, path);
    }
}

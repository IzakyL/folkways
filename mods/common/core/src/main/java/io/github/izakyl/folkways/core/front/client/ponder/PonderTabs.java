package io.github.izakyl.folkways.core.front.client.ponder;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.front.client.Lessons;
import io.github.izakyl.folkways.core.front.ui.screen.FacilityResidents;
import io.github.izakyl.folkways.core.front.ui.screen.PageKinds.BookPage;
import io.github.izakyl.folkways.core.front.ui.screen.PageKinds;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class PonderTabs {

    private static final ResourceLocation SEARCH =
        PlatformIds.of(FolkwaysCoreMod.CORE_ID, "book_search");
    /** The book's search boxes, which play the lesson on searching. */
    private static final Set<String> SEARCHES = Set.of("folkways.book.facilities.search", "folkways.resident.search",
        "folkways.resident.facilities.search", FacilityResidents.TOKEN + "search");

    private static Map<String, BookPage> byToken;
    private static Screen watching;

    private PonderTabs() {
    }

    static void tick() {
        Screen screen = Minecraft.getInstance().screen;
        if (screen != watching) {
            watching = screen;
            PonderHint.clear();
        }
        PonderHint.tick();
    }

    static void aim(Screen screen) {
        ModularUI ui = ModularUI.of(screen);
        if (ui == null) {
            PonderHint.clearHover();
            return;
        }
        Map<String, BookPage> pages = pages();
        for (UIElement element : ui.getLastHoveredElements()) {
            String token = element.getId();
            // While it is typed into, the ponder key is a letter like any other.
            if (token != null && SEARCHES.contains(token) && Lessons.has(SEARCH)
                    && !(element instanceof TextField field && field.isFocused())) {
                PonderHint.hover(SEARCH, null);
                return;
            }
            BookPage kind = token == null ? null : pages.get(token);
            if (kind != null) {
                ResourceLocation lesson = kind.lesson().orElse(kind.id());
                PonderHint.hover(Lessons.has(lesson) ? lesson : null,
                    Component.translatable(kind.nameKey()));
                return;
            }
        }
        PonderHint.clearHover();
    }

    private static Map<String, BookPage> pages() {
        if (byToken == null) {
            List<BookPage> declared = PageKinds.all();
            Map<String, BookPage> built = new LinkedHashMap<>();
            for (BookPage kind : declared) {
                built.put(kind.nameKey(), kind);
            }
            byToken = Map.copyOf(built);
        }
        return byToken;
    }
}

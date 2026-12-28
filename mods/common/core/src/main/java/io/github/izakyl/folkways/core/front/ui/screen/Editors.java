package io.github.izakyl.folkways.core.front.ui.screen;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import dev.vfyjxf.taffy.style.FlexWrap;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.core.front.api.ui.Draw;
import io.github.izakyl.folkways.core.front.api.ui.Editor;
import io.github.izakyl.folkways.core.front.api.ui.Pane;
import io.github.izakyl.folkways.core.front.api.ui.PanelClient;
import io.github.izakyl.folkways.core.front.api.ui.PanelSession;
import io.github.izakyl.folkways.core.front.api.ui.Rows;
import io.github.izakyl.folkways.core.front.api.ui.Tokens;
import io.github.izakyl.folkways.core.front.api.ui.Windows;
import io.github.izakyl.folkways.core.front.ui.UiRegistrations;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The editors registered for a page of the book: a button for each, opening it in a window of the book. */
final class Editors {
    private final ColonyPanel.Page page;
    private final List<Editor> editors;
    private final Map<ResourceLocation, Pane> opened = new LinkedHashMap<>();
    private Windows desk;

    Editors(ColonyPanel.Page page) {
        this.page = page;
        this.editors = UiRegistrations.editors(page);
    }

    boolean isEmpty() {
        return editors.isEmpty();
    }

    void windows(Windows desk) {
        this.desk = desk;
    }

    /** Only registered editors can be asked for. The state of one that is lasts until the book closes. */
    void connect(PanelSession session) {
        Set<ResourceLocation> connected = new HashSet<>();
        for (Editor editor : editors) {
            session.action(openKey(editor), () -> {
                if (connected.add(editor.id())) {
                    editor.draw().get().connect(session);
                }
            });
        }
    }

    private String openKey(Editor editor) {
        return "editor.open." + page.name().toLowerCase(Locale.ROOT) + "." + editor.id();
    }

    // One button per editor, wrapping onto further lines when the page is narrow.
    UIElement launchers(Player player) {
        UIElement strip = Rows.strip();
        strip.layout(layout -> layout.flexWrap(FlexWrap.WRAP).gapAll(Rows.GAP).flexShrink(0));
        Tokens.name(strip, "folkways.book.editors." + page.name().toLowerCase(Locale.ROOT));
        for (Editor editor : editors) {
            Button open = Rows.wearing();
            open.layout(layout -> layout.widthAuto().height(20).flexShrink(0).gapAll(Rows.GAP).paddingHorizontal(4));
            open.addChildren(Rows.icon(SettingsPage.iconOf(editor.icon())),
                Rows.worn(Component.translatable(editor.nameKey())));
            open.setOnClick(event -> editor(player, editor).open());
            Tokens.name(open, "folkways.book.open." + Tokens.of(editor.id()));
            strip.addChildren(open);
        }
        return strip;
    }

    private Pane editor(Player player, Editor editor) {
        // Built once in a book's lifetime. The session delivers changes to the editor's data in place.
        return opened.computeIfAbsent(editor.id(), id -> {
            PanelClient.send(openKey(editor));
            Draw drawn = editor.draw().get();
            UIElement content = drawn.build(player);
            List<UIElement> actions = drawn.actions();
            UIElement body = Rows.page();
            if (!actions.isEmpty()) {
                body.addChildren(Rows.actions(actions.toArray(UIElement[]::new)));
            }
            body.addChildren(content);
            body.layout(layout -> layout.flexGrow(1).flexShrink(1).minHeight(0));
            drawn.windows(player, desk);
            return desk.add(Tokens.of(id), Component.translatable(editor.nameKey()), body,
                editor.width(), editor.height());
        });
    }
}
